package com.tinyclass.storage;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
class DriveClient {
    private static final String FILES = "/drive/v3/files";
    private static final String UPLOAD = "/upload/drive/v3/files";
    private static final String FOLDER = "application/vnd.google-apps.folder";
    private static final Duration NETWORK_TIMEOUT = Duration.ofSeconds(25);
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final DriveSettings settings;
    private final JsonMapper json;

    DriveClient(DriveSettings settings, JsonMapper json) { this.settings = settings; this.json = json; }

    URI authorization(String state, String challenge) {
        return query(settings.authorization, Map.of("client_id", settings.clientId, "redirect_uri", settings.callback,
                "response_type", "code", "scope", DriveSettings.SCOPE, "access_type", "offline",
                "prompt", "consent select_account", "state", state,
                "code_challenge", challenge, "code_challenge_method", "S256"));
    }

    Tokens exchange(String code, String verifier) throws IOException {
        return tokens(Map.of("client_id", settings.clientId, "client_secret", settings.clientSecret,
                "grant_type", "authorization_code", "code", code, "code_verifier", verifier, "redirect_uri", settings.callback));
    }

    Tokens refresh(String refreshToken) throws IOException {
        return tokens(Map.of("client_id", settings.clientId, "client_secret", settings.clientSecret,
                "grant_type", "refresh_token", "refresh_token", refreshToken));
    }

    private Tokens tokens(Map<String, String> form) throws IOException {
        var response = exchange(HttpRequest.newBuilder(settings.token).timeout(NETWORK_TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(encode(form))).build());
        var body = parse(response.body());
        if (response.statusCode() != 200) throw new Failure(response.statusCode(), body.path("error").asText(""));
        String access = body.path("access_token").asText("");
        if (access.isBlank() || !"Bearer".equalsIgnoreCase(body.path("token_type").asText(""))) throw new IOException("Invalid Drive token response");
        return new Tokens(access, body.path("refresh_token").asText(""), body.path("scope").asText(""));
    }

    Account account(String token) throws IOException {
        var user = request(token, "/drive/v3/about", Map.of("fields", "user(permissionId,emailAddress)"))
                .path("user");
        String accountId = identifier(user.path("permissionId").asText(""));
        String email = user.path("emailAddress").asText("");
        if (email.length() > 254) throw new IOException("Invalid Drive account email");
        return new Account(accountId, email);
    }

    String folder(String token, UUID teacher) throws IOException {
        var candidates = request(token, FILES, Map.of("fields", "files(id)", "pageSize", "1", "spaces", "drive",
                "q", "trashed = false and mimeType = '" + FOLDER
                        + "' and appProperties has { key='tinyclassTeacher' and value='" + teacher + "' }"));
        var first = candidates.path("files").path(0);
        if (!first.isMissingNode()) return identifier(first.path("id").asText(""));
        var body = Map.of("name", "TinyClass", "mimeType", FOLDER, "appProperties", Map.of("tinyclassTeacher", teacher.toString()));
        return identifier(success(exchange(jsonRequest(token, FILES, Map.of("fields", "id"), body))).path("id").asText(""));
    }

    void verifyFolder(String token, String id, UUID teacher) throws IOException {
        var folder = request(token, FILES + "/" + identifier(id), Map.of("fields", "mimeType,trashed,appProperties"));
        if (folder.path("trashed").asBoolean(false) || !FOLDER.equals(folder.path("mimeType").asText(""))
                || !teacher.toString().equals(folder.path("appProperties").path("tinyclassTeacher").asText(""))) {
            throw new IOException("Original Drive folder is unavailable");
        }
    }

    String generateId(String token) throws IOException {
        return identifier(request(token, FILES + "/generateIds", Map.of("count", "1", "space", "drive", "type", "files"))
                .path("ids").path(0).asText(""));
    }

    URI startUpload(String token, String folderId, String id, StoredFile file) throws IOException {
        var target = query(settings.api.resolve(UPLOAD), Map.of("uploadType", "resumable", "fields", "id,size"));
        var metadata = Map.of("id", id, "name", file.getOriginalName(), "mimeType", file.getMimeType(), "parents", List.of(folderId));
        var response = exchange(authenticated(token, target)
                .header("Content-Type", "application/json")
                .header("X-Upload-Content-Type", file.getMimeType())
                .header("X-Upload-Content-Length", Long.toString(file.getSizeBytes()))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(metadata))).build());
        if (response.statusCode() / 100 != 2) throw error(response);
        URI location;
        try {
            location = target.resolve(response.headers().firstValue("Location").orElseThrow());
        } catch (RuntimeException badLocation) {
            throw new IOException("Invalid Drive upload URL");
        }
        if (!settings.api.getScheme().equals(location.getScheme()) || !settings.api.getAuthority().equals(location.getAuthority())
                || !UPLOAD.equals(location.getPath()) || location.getRawFragment() != null) {
            throw new IOException("Invalid Drive upload URL");
        }
        return location;
    }

    UploadProgress uploadChunk(String token, URI location, byte[] buffer, long start, int offset, int count, long total)
            throws IOException {
        return upload(token, location, "bytes " + start + "-" + (start + count - 1) + "/" + total,
                HttpRequest.BodyPublishers.ofByteArray(buffer, offset, count));
    }

    UploadProgress uploadStatus(String token, URI location, long total) throws IOException {
        return upload(token, location, "bytes */" + total, HttpRequest.BodyPublishers.noBody());
    }

    private UploadProgress upload(String token, URI location, String range, HttpRequest.BodyPublisher body) throws IOException {
        var response = exchange(authenticated(token, location).header("Content-Range", range).PUT(body).build());
        if (response.statusCode() == 308) {
            String received = response.headers().firstValue("Range").orElse("");
            if (received.isEmpty()) return new UploadProgress(0, null);
            if (!received.matches("bytes=0-\\d{1,12}")) throw new IOException("Invalid Drive upload offset");
            return new UploadProgress(Long.parseLong(received.substring(8)) + 1, null);
        }
        var file = success(response);
        long size = file.path("size").asLong(-1);
        return new UploadProgress(size, identifier(file.path("id").asText("")));
    }

    void verifyFile(String token, String id, long size, String checksum) throws IOException {
        var file = request(token, FILES + "/" + identifier(id), Map.of("fields", "size,trashed,sha256Checksum"));
        String actual = file.path("sha256Checksum").asText("");
        if (file.path("trashed").asBoolean(false) || file.path("size").asLong(-1) != size
                || (!actual.isEmpty() && !actual.equalsIgnoreCase(checksum))) {
            throw new IOException("Drive file missing or changed");
        }
    }

    InputStream download(String token, String id, long offset, long size) throws IOException {
        var url = query(settings.api.resolve(FILES + "/" + identifier(id)), Map.of("alt", "media"));
        var connection = (HttpURLConnection) url.toURL().openConnection();
        connection.setConnectTimeout(5000);
        connection.setReadTimeout((int) NETWORK_TIMEOUT.toMillis());
        connection.setUseCaches(false);
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setRequestProperty("Range", "bytes=" + offset + "-");
        try {
            int status = connection.getResponseCode();
            boolean matchesRange = status == 206 && Objects.equals(
                    "bytes " + offset + "-" + (size - 1) + "/" + size, connection.getHeaderField("Content-Range"));
            if (!matchesRange && !(offset == 0 && status == 200)) {
                throw new IOException("Unexpected Drive download response");
            }
            return new FilterInputStream(connection.getInputStream()) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { connection.disconnect(); }
                }
            };
        } catch (IOException | RuntimeException failure) {
            connection.disconnect();
            throw failure;
        }
    }

    void delete(String token, String id) throws IOException {
        URI target = settings.api.resolve(FILES + "/" + identifier(id));
        var response = exchange(authenticated(token, target).DELETE().build());
        if (response.statusCode() != 204 && response.statusCode() != 404) throw error(response);
    }

    private JsonNode request(String token, String path, Map<String, String> parameters) throws IOException {
        return success(exchange(authenticated(token, query(settings.api.resolve(path), parameters)).GET().build()));
    }

    private HttpRequest jsonRequest(String token, String path, Map<String, String> parameters, Map<String, ?> body) {
        return authenticated(token, query(settings.api.resolve(path), parameters)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
    }

    private HttpRequest.Builder authenticated(String token, URI target) {
        return HttpRequest.newBuilder(target).timeout(NETWORK_TIMEOUT).header("Authorization", "Bearer " + token);
    }

    private HttpResponse<String> exchange(HttpRequest request) throws IOException {
        try {
            return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Drive request interrupted", interrupted);
        }
    }

    private JsonNode success(HttpResponse<String> response) throws IOException {
        if (response.statusCode() / 100 != 2) throw error(response);
        return parse(response.body());
    }

    private Failure error(HttpResponse<String> response) {
        try {
            return new Failure(response.statusCode(), parse(response.body()).path("error").path("errors").path(0).path("reason").asText(""));
        } catch (IOException malformed) {
            return new Failure(response.statusCode(), "");
        }
    }

    private JsonNode parse(String body) throws IOException {
        try {
            JsonNode parsed = json.readTree(body);
            if (parsed == null || !parsed.isObject()) throw new IOException("Invalid Drive response");
            return parsed;
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid Drive response");
        }
    }

    static String identifier(String value) throws IOException {
        if (!value.matches("[a-zA-Z0-9_-]{1,255}")) throw new IOException("Invalid Drive identifier");
        return value;
    }

    private static URI query(URI base, Map<String, String> parameters) { return URI.create(base + "?" + encode(parameters)); }

    private static String encode(Map<String, String> parameters) {
        return parameters.entrySet().stream().map(entry -> URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8)
                + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8)).collect(Collectors.joining("&"));
    }

    record Account(String id, String email) {}
    record Tokens(String access, String refresh, String scope) {}
    record UploadProgress(long offset, String id) {}

    static final class Failure extends IOException {
        final int status;
        final String reason;

        Failure(int status, String reason) {
            super("Google Drive request returned HTTP " + status);
            this.status = status;
            this.reason = reason;
        }
    }
}
