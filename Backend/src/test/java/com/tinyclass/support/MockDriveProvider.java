package com.tinyclass.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

public final class MockDriveProvider implements AutoCloseable {
    public static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    public static final String CLIENT = "mock-drive-client";
    public static final String SECRET = "synthetic-drive-secret";
    private static final String FOLDER = "application/vnd.google-apps.folder";
    private static final String UPLOAD = "/upload/drive/v3/files";
    private static final String FILES = "/drive/v3/files";
    private final JsonMapper json = new JsonMapper();
    private final HttpServer server;
    private final AtomicInteger sequence = new AtomicInteger();
    private final Map<String, Authorization> pending = new ConcurrentHashMap<>();
    private final Map<String, Folder> folders = new ConcurrentHashMap<>();
    private final Map<String, Upload> uploads = new ConcurrentHashMap<>();
    private final Map<String, byte[]> files = new ConcurrentHashMap<>();
    public final List<String> ranges = new CopyOnWriteArrayList<>();
    public final List<Long> uploadStarts = new CopyOnWriteArrayList<>();
    public final AtomicInteger probes = new AtomicInteger();
    public volatile String account = "original-account";
    public volatile boolean revokeRefresh;
    public volatile boolean interruptUpload;
    public volatile boolean quotaExceeded;

    public MockDriveProvider() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    public String base() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    public void reset() {
        pending.clear();
        folders.clear();
        uploads.clear();
        files.clear();
        ranges.clear();
        uploadStarts.clear();
        probes.set(0);
        account = "original-account";
        revokeRefresh = false;
        interruptUpload = false;
        quotaExceeded = false;
    }

    private void handle(HttpExchange request) throws IOException {
        try (request) {
            try {
                switch (request.getRequestURI().getPath()) {
                    case "/authorize" -> authorize(request);
                    case "/token" -> token(request);
                    case "/drive/v3/about" -> send(request, 200, Map.of("user", Map.of(
                            "permissionId", owner(request), "emailAddress", owner(request) + "@example.test")));
                    case FILES -> folder(request);
                    case FILES + "/generateIds" -> send(request, 200, Map.of("ids", List.of("file-" + sequence.incrementAndGet())));
                    case UPLOAD -> upload(request);
                    default -> file(request);
                }
            } catch (Exception failure) {
                send(request, 400, Map.of("error", "mock_invalid_request"));
            }
        }
    }

    private void authorize(HttpExchange request) throws IOException {
        var input = query(request.getRequestURI().getRawQuery());
        if (!CLIENT.equals(input.get("client_id")) || !SCOPE.equals(input.get("scope"))
                || !"offline".equals(input.get("access_type")) || !"S256".equals(input.get("code_challenge_method"))) {
            throw new IOException("Unexpected authorization request");
        }
        String code = UUID.randomUUID().toString();
        pending.put(code, new Authorization(account, input.get("redirect_uri"), input.get("code_challenge")));
        request.getResponseHeaders().set("Location", input.get("redirect_uri") + "?state=" + input.get("state") + "&code=" + code);
        request.sendResponseHeaders(302, -1);
    }

    private void token(HttpExchange request) throws Exception {
        var input = query(new String(request.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        if (!CLIENT.equals(input.get("client_id")) || !SECRET.equals(input.get("client_secret"))) throw new IOException();
        if ("authorization_code".equals(input.get("grant_type"))) {
            var authorization = pending.remove(input.get("code"));
            String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(input.get("code_verifier").getBytes(StandardCharsets.UTF_8)));
            if (authorization == null || !authorization.challenge().equals(challenge)
                    || !authorization.callback().equals(input.get("redirect_uri"))) {
                send(request, 400, Map.of("error", "invalid_grant"));
                return;
            }
            send(request, 200, Map.of("access_token", "access-" + authorization.account(), "token_type", "Bearer",
                    "refresh_token", "refresh-" + authorization.account(), "scope", SCOPE));
        } else if (revokeRefresh) {
            send(request, 400, Map.of("error", "invalid_grant"));
        } else {
            String refresh = input.get("refresh_token");
            if (!refresh.startsWith("refresh-")) throw new IOException();
            send(request, 200, Map.of("access_token", "access-" + refresh.substring(8), "token_type", "Bearer"));
        }
    }

    private void folder(HttpExchange request) throws IOException {
        String owner = owner(request);
        if ("GET".equals(request.getRequestMethod())) {
            String filter = query(request.getRequestURI().getRawQuery()).get("q");
            send(request, 200, Map.of("files", folders.entrySet().stream().filter(entry -> owner.equals(entry.getValue().owner())
                    && filter.contains(entry.getValue().teacher())).map(entry -> Map.of("id", entry.getKey())).toList()));
            return;
        }
        JsonNode body = json.readTree(request.getRequestBody());
        String teacher = body.path("appProperties").path("tinyclassTeacher").asText("");
        if (teacher.isBlank() || !FOLDER.equals(body.path("mimeType").asText(""))) throw new IOException();
        String id = "folder-" + sequence.incrementAndGet();
        folders.put(id, new Folder(owner, teacher));
        send(request, 200, Map.of("id", id));
    }

    private void upload(HttpExchange request) throws Exception {
        String owner = owner(request);
        if ("POST".equals(request.getRequestMethod())) {
            if (quotaExceeded) {
                send(request, 403, Map.of("error", Map.of("errors", List.of(Map.of("reason", "storageQuotaExceeded")))));
                return;
            }
            JsonNode body = json.readTree(request.getRequestBody());
            String id = body.path("id").asText("");
            var folder = folders.get(body.path("parents").path(0).asText(""));
            if (id.isEmpty() || folder == null || !owner.equals(folder.owner()) || body.has("permissions")) throw new IOException();
            int size = Integer.parseInt(request.getRequestHeaders().getFirst("X-Upload-Content-Length"));
            uploads.put(id, new Upload(id, owner, size, new ByteArrayOutputStream()));
            request.getResponseHeaders().set("Location", base() + UPLOAD + "?upload_id=" + id);
            request.sendResponseHeaders(200, -1);
            return;
        }
        var upload = uploads.get(query(request.getRequestURI().getRawQuery()).get("upload_id"));
        if (upload == null || !upload.owner().equals(owner)) throw new IOException();
        String range = request.getRequestHeaders().getFirst("Content-Range");
        if (range.startsWith("bytes */")) {
            probes.incrementAndGet();
            reportProgress(request, upload);
            return;
        }
        long offset = Long.parseLong(range.substring(6, range.indexOf('-')));
        byte[] bytes = request.getRequestBody().readAllBytes();
        uploadStarts.add(offset);
        if (offset != upload.bytes().size() || bytes.length + offset > upload.size()) throw new IOException();
        if (interruptUpload && offset == 0 && bytes.length > 1) {
            upload.bytes().write(bytes, 0, bytes.length / 2);
            reportProgress(request, upload);
        } else if (interruptUpload && offset < upload.size() / 2) {
            upload.bytes().write(bytes);
            send(request, 503, Map.of("error", "simulated-interruption"));
        } else {
            upload.bytes().write(bytes);
            reportProgress(request, upload);
        }
    }

    private void reportProgress(HttpExchange request, Upload upload) throws IOException {
        int size = upload.bytes().size();
        if (size == upload.size()) {
            files.put(upload.id(), upload.bytes().toByteArray());
            send(request, 200, Map.of("id", upload.id(), "size", Integer.toString(size)));
        } else {
            if (size > 0) request.getResponseHeaders().set("Range", "bytes=0-" + (size - 1));
            request.sendResponseHeaders(308, -1);
        }
    }

    private void file(HttpExchange request) throws Exception {
        String id = request.getRequestURI().getPath().substring((FILES + "/").length());
        String owner = owner(request);
        var folder = folders.get(id);
        if (folder != null && folder.owner().equals(owner)) {
            send(request, 200, Map.of("mimeType", FOLDER, "trashed", false, "appProperties", Map.of("tinyclassTeacher", folder.teacher())));
            return;
        }
        byte[] content = files.get(id);
        var upload = uploads.get(id);
        if (content == null || upload == null || !upload.owner().equals(owner)) {
            send(request, 404, Map.of("error", "not-found"));
        } else if ("DELETE".equals(request.getRequestMethod())) {
            files.remove(id);
            request.sendResponseHeaders(204, -1);
        } else if ("alt=media".equals(request.getRequestURI().getRawQuery())) {
            String range = request.getRequestHeaders().getFirst("Range");
            ranges.add(range);
            int offset = Integer.parseInt(range.substring(6, range.length() - 1));
            byte[] body = Arrays.copyOfRange(content, offset, content.length);
            request.getResponseHeaders().set("Content-Range", "bytes " + offset + "-" + (content.length - 1) + "/" + content.length);
            request.sendResponseHeaders(206, body.length);
            request.getResponseBody().write(body);
        } else {
            send(request, 200, Map.of("size", Integer.toString(content.length), "trashed", false,
                    "sha256Checksum", HexFormat.of().formatHex(sha256(content))));
        }
    }

    private static String owner(HttpExchange request) throws IOException {
        String authorization = request.getRequestHeaders().getFirst("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer access-")) throw new IOException();
        return authorization.substring(14);
    }

    public static Map<String, String> query(String value) {
        var result = new HashMap<String, String>();
        if (value == null) return result;
        for (String part : value.split("&")) {
            String[] pair = part.split("=", 2);
            result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        return result;
    }

    private byte[] sha256(byte[] value) throws Exception { return MessageDigest.getInstance("SHA-256").digest(value); }

    private void send(HttpExchange request, int status, Object value) throws IOException {
        byte[] body = json.writeValueAsBytes(value);
        request.getResponseHeaders().set("Content-Type", "application/json");
        request.sendResponseHeaders(status, body.length);
        request.getResponseBody().write(body);
    }

    @Override public void close() { server.stop(0); }

    private record Authorization(String account, String callback, String challenge) {}
    private record Folder(String owner, String teacher) {}
    private record Upload(String id, String owner, int size, ByteArrayOutputStream bytes) {}
}
