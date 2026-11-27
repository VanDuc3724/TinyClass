package com.tinyclass.storage;

import com.tinyclass.auth.UserAccount;
import com.tinyclass.auth.UserAccountRepository;
import com.tinyclass.support.ApiBrowser;
import com.tinyclass.support.MockDriveProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "tinyclass.auth.attempt-limit=1000")
@ActiveProfiles("test")
class GoogleDriveStorageTests {
    private static final String TEACHER = "drive-teacher@example.test";
    private static final String OTHER = "drive-other@example.test";
    private static final String PASSWORD = "Synthetic-drive-password-2026";
    private static final String DRIVE = "/storage-connections/drive";
    private static final String CALLBACK = DRIVE + "/callback?";
    private static final MockDriveProvider google = provider();

    @Autowired private Environment env;
    @Autowired private JsonMapper json;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserAccountRepository users;
    @Autowired private PasswordEncoder passwords;

    @DynamicPropertySource static void driveConfig(DynamicPropertyRegistry registry) {
        registry.add("tinyclass.drive.enabled", () -> true);
        registry.add("tinyclass.drive.client-id", () -> MockDriveProvider.CLIENT);
        registry.add("tinyclass.drive.client-secret", () -> MockDriveProvider.SECRET);
        registry.add("tinyclass.drive.token-key", () -> Base64.getEncoder().encodeToString(new byte[32]));
        registry.add("tinyclass.drive.api-base", google::base);
        registry.add("tinyclass.drive.authorization-uri", () -> google.base() + "/authorize");
        registry.add("tinyclass.drive.token-uri", () -> google.base() + "/token");
    }

    @BeforeEach void prepare() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("tinyclass_test");
        jdbc.execute("TRUNCATE users, audit_events CASCADE");
        users.saveAndFlush(new UserAccount(TEACHER, passwords.encode(PASSWORD), "Drive teacher", "TEACHER"));
        users.saveAndFlush(new UserAccount(OTHER, passwords.encode(PASSWORD), "Parent", "PARENT"));
        google.reset();
    }

    @AfterAll static void stopProvider() { google.close(); }

    @Test void usesASeparateOneTimeOAuthGrantAndServesResumedDriveUploadsThroughTeacherAuthorization() throws Exception {
        google.interruptUpload = true;
        try (var teacher = login(TEACHER); var other = login(OTHER); var secondSession = login(TEACHER)) {
            assertThat(teacher.write("POST", DRIVE + "/connect", Map.of(), false).status()).isEqualTo(403);
            assertThat(teacher.get(DRIVE).data().path("enabled").asBoolean()).isTrue();
            String callback = authorize(teacher);
            assertThat(finish(secondSession, callback)).contains("drive=invalid-state");
            assertThat(finish(teacher, callback.replaceFirst("state=[^&]+", "state=" + "A".repeat(43)))).contains("drive=invalid-state");
            assertThat(finish(teacher, callback)).contains("drive=connected");
            assertThat(finish(teacher, callback)).contains("drive=invalid-state");
            assertThat(jdbc.queryForObject("select count(*) from auth_identities", Integer.class)).isZero();
            assertThat(jdbc.queryForObject("select refresh_token_ciphertext from storage_connections where provider='GOOGLE_DRIVE'", String.class))
                    .isNotBlank().doesNotContain("refresh-original-account");

            JsonNode drive = connection(teacher, "GOOGLE_DRIVE");
            String driveId = drive.path("id").asText();
            String localId = connection(teacher, "LOCAL").path("id").asText();
            assertThat(drive.path("accountEmail").asText()).isEqualTo("original-account@example.test");
            assertThat(drive.path("isDefault").asBoolean()).isFalse();
            assertThat(other.post("/storage-connections/" + driveId + "/default", Map.of()).status()).isEqualTo(403);
            assertThat(teacher.post("/storage-connections/" + driveId + "/default", Map.of()).status()).isEqualTo(200);

            int chunk = GoogleDriveStorageAdapter.CHUNK;
            byte[] pdf = pdf(chunk + 21);
            var remote = teacher.multipart("/files", "drive.pdf", "application/pdf", pdf, Map.of(), true);
            assertThat(remote.status()).withFailMessage(remote.body().toString()).isEqualTo(201);
            assertThat(remote.data().path("provider").asText()).isEqualTo("GOOGLE_DRIVE");
            assertThat(remote.data().toString()).doesNotContain("storageKey", "rootReference", "access-original-account");
            assertThat(google.uploadStarts).containsExactly(0L, (long) chunk / 2, (long) chunk);
            assertThat(google.probes.get()).isEqualTo(1);
            UUID id = UUID.fromString(remote.data().path("id").asText());
            assertThat(jdbc.queryForObject("select count(*) from file_chunks where file_id=?", Integer.class, id)).isZero();
            String api = "/files/" + id + "/content";
            assertThat(other.binaryGet(api, Map.of()).statusCode()).isEqualTo(403);
            int offset = chunk - 8;
            var range = teacher.binaryGet(api, Map.of("Range", "bytes=" + offset + "-" + (offset + 15)));
            assertThat(range.statusCode()).isEqualTo(206);
            assertThat(range.body()).isEqualTo(Arrays.copyOfRange(pdf, offset, offset + 16));
            assertThat(google.ranges).containsExactly("bytes=" + offset + "-");

            assertThat(teacher.multipart("/files", "local.pdf", "application/pdf", pdf(64), Map.of("storageConnectionId", localId), true)
                    .data().path("provider").asText()).isEqualTo("LOCAL");
            assertThat(teacher.post("/storage-connections/" + localId + "/default", Map.of()).status()).isEqualTo(200);
            assertThat(teacher.binaryGet(api, Map.of()).body()).isEqualTo(pdf);
        }
    }

    @Test void preservesTheConnectedAccountFilesAndDefaultThroughQuotaErrorsRevocationAndReconnect() throws Exception {
        try (var teacher = login(TEACHER)) {
            assertThat(finish(teacher, authorize(teacher))).contains("drive=connected");
            String driveId = connection(teacher, "GOOGLE_DRIVE").path("id").asText();
            assertThat(teacher.post("/storage-connections/" + driveId + "/default", Map.of()).status()).isEqualTo(200);
            byte[] content = pdf(70);
            var uploaded = teacher.multipart("/files", "persistent.pdf", "application/pdf", content, Map.of(), true);
            assertThat(uploaded.status()).isEqualTo(201);
            String id = uploaded.data().path("id").asText();
            String api = "/files/" + id + "/content";

            google.quotaExceeded = true;
            var failed = teacher.multipart("/files", "quota.pdf", "application/pdf", pdf(71), Map.of(), true);
            assertThat(failed.status()).isEqualTo(409);
            assertThat(failed.body().path("code").asText()).isEqualTo("DRIVE_QUOTA_EXCEEDED");
            assertThat(connection(teacher, "GOOGLE_DRIVE").path("usedBytes").asLong()).isEqualTo(content.length);

            google.revokeRefresh = true;
            assertThat(teacher.binaryGet(api, Map.of()).statusCode()).isEqualTo(503);
            JsonNode broken = connection(teacher, "GOOGLE_DRIVE");
            assertThat(broken.path("status").asText()).isEqualTo("ERROR");
            assertThat(broken.path("isDefault").asBoolean()).isTrue();
            assertThat(jdbc.queryForObject("select refresh_token_ciphertext from storage_connections where provider='GOOGLE_DRIVE'", String.class)).isNull();
            assertThat(teacher.multipart("/files", "no-fallback.pdf", "application/pdf", pdf(64), Map.of(), true).status()).isEqualTo(503);
            assertThat(jdbc.queryForObject("select count(*) from file_chunks", Integer.class)).isZero();

            google.account = "other-account";
            assertThat(finish(teacher, authorize(teacher))).contains("drive=wrong-account");
            google.account = "original-account";
            google.revokeRefresh = false;
            assertThat(finish(teacher, authorize(teacher))).contains("drive=connected");
            assertThat(connection(teacher, "GOOGLE_DRIVE").path("id").asText()).isEqualTo(driveId);
            assertThat(teacher.binaryGet(api, Map.of()).body()).isEqualTo(content);

            assertThat(teacher.post(DRIVE + "/disconnect", Map.of()).status()).isEqualTo(200);
            assertThat(connection(teacher, "GOOGLE_DRIVE").path("status").asText()).isEqualTo("DISCONNECTED");
            assertThat(teacher.binaryGet(api, Map.of()).statusCode()).isEqualTo(503);
            assertThat(teacher.get("/files/" + id).data().path("status").asText()).isEqualTo("READY");
        }
    }

    private JsonNode connection(ApiBrowser browser, String provider) throws Exception {
        for (var connection : browser.get("/storage-connections").data()) {
            if (provider.equals(connection.path("provider").asText())) return connection;
        }
        throw new AssertionError("Storage provider not present: " + provider);
    }

    private String authorize(ApiBrowser teacher) throws Exception {
        String url = teacher.post(DRIVE + "/connect", Map.of()).data().path("authorizationUrl").asText();
        var params = MockDriveProvider.query(URI.create(url).getRawQuery());
        assertThat(params).containsEntry("scope", MockDriveProvider.SCOPE).containsEntry("client_id", MockDriveProvider.CLIENT);
        var grant = teacher.rawGet(url);
        assertThat(grant.statusCode()).isEqualTo(302);
        return URI.create(grant.headers().firstValue("Location").orElseThrow()).getRawQuery();
    }

    private String finish(ApiBrowser browser, String callback) throws Exception {
        var response = browser.rawGet(CALLBACK + callback);
        assertThat(response.statusCode()).isEqualTo(303);
        return response.headers().firstValue("Location").orElseThrow();
    }

    private ApiBrowser login(String email) throws Exception {
        var browser = new ApiBrowser("http://127.0.0.1:" + env.getProperty("local.server.port"), json);
        assertThat(browser.post("/auth/login", Map.of("email", email, "password", PASSWORD)).status()).isEqualTo(200);
        return browser;
    }

    private static byte[] pdf(int length) {
        byte[] data = new byte[length];
        new Random(7).nextBytes(data);
        byte[] header = "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, data, 0, header.length);
        return data;
    }

    private static MockDriveProvider provider() {
        try { return new MockDriveProvider(); }
        catch (IOException failure) { throw new IllegalStateException(failure); }
    }
}
