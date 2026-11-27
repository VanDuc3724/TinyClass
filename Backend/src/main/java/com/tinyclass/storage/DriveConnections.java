package com.tinyclass.storage;

import com.tinyclass.common.api.ApiException;
import com.tinyclass.common.persistence.DomainStore;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
class DriveConnections {
    private static final String PROVIDER = "GOOGLE_DRIVE";
    private final DriveSettings settings;
    private final DriveClient drive;
    private final DriveTokenCipher cipher;
    private final JdbcTemplate jdbc;
    private final DomainStore db;
    private final TransactionTemplate tx;
    private final TransactionTemplate independent;
    private final SecureRandom random = new SecureRandom();

    DriveConnections(DriveSettings settings, DriveClient drive, DriveTokenCipher cipher, JdbcTemplate jdbc,
            DomainStore db, PlatformTransactionManager transactions) {
        this.settings = settings;
        this.drive = drive;
        this.cipher = cipher;
        this.jdbc = jdbc;
        this.db = db;
        this.tx = new TransactionTemplate(transactions);
        this.independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    boolean enabled() { return settings.enabled; }

    URI authorize(UUID teacher, String sessionId) {
        if (!enabled()) throw unavailable();
        String state = randomValue();
        String verifier = randomValue();
        tx.executeWithoutResult(status -> {
            lockTeacher(teacher);
            jdbc.update("""
                    INSERT INTO drive_oauth_attempts(teacher_id,session_hash,state_hash,verifier,expires_at)
                    VALUES (?,?,?,?,now()+interval '10 minutes') ON CONFLICT(teacher_id) DO UPDATE
                    SET session_hash=excluded.session_hash,state_hash=excluded.state_hash,
                    verifier=excluded.verifier,expires_at=excluded.expires_at,consumed_at=NULL
                    """, teacher, digest(sessionId), digest(state), verifier);
        });
        return drive.authorization(state, Base64.getUrlEncoder().withoutPadding().encodeToString(hash(verifier)));
    }

    String callback(UUID teacher, String sessionId, String state, String code, String denial, String trace) {
        if (!enabled() || sessionId == null || state == null || !state.matches("[A-Za-z0-9_-]{43}")) return "invalid-state";
        String sessionHash = digest(sessionId);
        String stateHash = digest(state);
        var verifier = jdbc.query("""
                UPDATE drive_oauth_attempts SET consumed_at=now()
                WHERE teacher_id=? AND session_hash=? AND state_hash=? AND expires_at>now() AND consumed_at IS NULL
                RETURNING verifier
                """, (row, index) -> row.getString(1), teacher, sessionHash, stateHash).stream().findFirst();
        if (verifier.isEmpty()) return "invalid-state";
        if (denial != null || code == null || code.isBlank() || code.length() > 4096) return "cancelled";

        var previous = byTeacher(teacher);
        try {
            var tokens = drive.exchange(code, verifier.orElseThrow());
            if (tokens.refresh().isBlank() || !DriveSettings.SCOPE.equals(tokens.scope().strip())) return "permission";
            var account = drive.account(tokens.access());
            if (previous != null && !account.id().equals(previous.account())) return "wrong-account";
            String folder;
            if (previous == null) {
                folder = drive.folder(tokens.access(), teacher);
            } else {
                folder = previous.folder();
                drive.verifyFolder(tokens.access(), folder, teacher);
            }
            String encrypted = cipher.encrypt(teacher, tokens.refresh());
            return Boolean.TRUE.equals(tx.execute(txStatus -> {
                lockTeacher(teacher);
                int removed = jdbc.update("""
                        DELETE FROM drive_oauth_attempts WHERE teacher_id=? AND session_hash=? AND state_hash=? AND expires_at>now()
                        """, teacher, sessionHash, stateHash);
                if (removed != 1) return false;
                var current = byTeacher(teacher);
                if (!Objects.equals(previous, current)) return false;
                UUID id = current == null ? UUID.randomUUID() : current.id();
                jdbc.update("""
                        INSERT INTO storage_connections(id,teacher_id,provider,display_name,root_reference,google_account_id,
                            google_account_email,refresh_token_ciphertext,token_key_version,granted_scopes,status,is_default,
                            connected_at,created_at,updated_at,version)
                        VALUES (?,?,'GOOGLE_DRIVE','Google Drive',?,?,?,?,?,jsonb_build_array(?::text),'CONNECTED',false,now(),now(),now(),0)
                        ON CONFLICT (id) DO UPDATE SET google_account_email=excluded.google_account_email,
                            refresh_token_ciphertext=excluded.refresh_token_ciphertext,token_key_version=excluded.token_key_version,
                            granted_scopes=excluded.granted_scopes,status='CONNECTED',connected_at=now(),updated_at=now(),
                            version=storage_connections.version+1
                        """, id, teacher, folder, account.id(), account.email(), encrypted, DriveTokenCipher.VERSION, DriveSettings.SCOPE);
                db.audit(teacher, "DRIVE_CONNECTED", "STORAGE_CONNECTION", id, Map.of("provider", PROVIDER), null, trace);
                return true;
            })) ? "connected" : "retry";
        } catch (IOException failure) {
            return "unavailable";
        }
    }

    void disconnect(UUID teacher, String trace) {
        tx.executeWithoutResult(status -> {
            lockTeacher(teacher);
            jdbc.update("DELETE FROM drive_oauth_attempts WHERE teacher_id=?", teacher);
            var connection = byTeacher(teacher);
            if (connection == null) return;
            int changed = jdbc.update("""
                    UPDATE storage_connections SET status='DISCONNECTED',refresh_token_ciphertext=NULL,token_key_version=NULL,
                        updated_at=now(),version=version+1 WHERE id=? AND status<>'DISCONNECTED'
                    """, connection.id());
            if (changed != 0) db.audit(teacher, "DRIVE_DISCONNECTED", "STORAGE_CONNECTION", connection.id(),
                    Map.of("provider", PROVIDER), null, trace);
        });
    }

    void selectDefault(UUID teacher, UUID connectionId, String trace) {
        tx.executeWithoutResult(status -> {
            lockTeacher(teacher);
            var selected = db.rows("SELECT id,provider,status,is_default FROM storage_connections WHERE id=? AND teacher_id=? FOR UPDATE",
                    connectionId, teacher).stream().findFirst().orElseThrow(DriveConnections::missing);
            if (!"CONNECTED".equals(selected.get("status")) || (PROVIDER.equals(selected.get("provider")) && !enabled())) throw unavailable();
            if (Boolean.TRUE.equals(selected.get("isDefault"))) return;
            jdbc.update("UPDATE storage_connections SET is_default=false,updated_at=now(),version=version+1 WHERE teacher_id=? AND is_default", teacher);
            jdbc.update("UPDATE storage_connections SET is_default=true,updated_at=now(),version=version+1 WHERE id=?", connectionId);
            db.audit(teacher, "STORAGE_DEFAULT_CHANGED", "STORAGE_CONNECTION", connectionId, Map.of("provider", selected.get("provider")), null, trace);
        });
    }

    Credential credential(UUID connectionId) throws IOException {
        if (!enabled()) throw unavailable();
        var stored = jdbc.query("""
                SELECT teacher_id,root_reference,refresh_token_ciphertext,token_key_version
                FROM storage_connections WHERE id=? AND provider='GOOGLE_DRIVE' AND status='CONNECTED'
                """, (row, index) -> new StoredCredential(row.getObject(1, UUID.class), row.getString(2), row.getString(3), row.getString(4)),
                connectionId).stream().findFirst().orElseThrow(DriveConnections::unavailable);
        if (stored.encrypted() == null) throw reconnect();
        String refresh;
        try {
            refresh = cipher.decrypt(stored.teacher(), stored.encrypted(), stored.version());
        } catch (IllegalArgumentException | IllegalStateException unusableKey) {
            throw unavailable();
        }
        try {
            var tokens = drive.refresh(refresh);
            if (!tokens.refresh().isBlank() && !tokens.refresh().equals(refresh)) {
                String encrypted = cipher.encrypt(stored.teacher(), tokens.refresh());
                independent.executeWithoutResult(status -> jdbc.update("""
                        UPDATE storage_connections SET refresh_token_ciphertext=?,updated_at=now(),version=version+1
                        WHERE id=? AND status='CONNECTED' AND refresh_token_ciphertext=?
                        """, encrypted, connectionId, stored.encrypted()));
            }
            return new Credential(tokens.access(), stored.folder());
        } catch (DriveClient.Failure failure) {
            if (!"invalid_grant".equals(failure.reason)) throw failure;
            independent.executeWithoutResult(status -> {
                int changed = jdbc.update("""
                        UPDATE storage_connections SET status='ERROR',refresh_token_ciphertext=NULL,token_key_version=NULL,
                            updated_at=now(),version=version+1 WHERE id=? AND status='CONNECTED' AND refresh_token_ciphertext=?
                        """, connectionId, stored.encrypted());
                if (changed != 0) db.audit(stored.teacher(), "DRIVE_RECONNECT_REQUIRED", "STORAGE_CONNECTION", connectionId,
                        Map.of("provider", PROVIDER), null, null);
            });
            throw reconnect();
        }
    }

    @Scheduled(fixedDelay = 600_000)
    void expireAttempts() {
        if (enabled()) jdbc.update("DELETE FROM drive_oauth_attempts WHERE expires_at<=now()");
    }

    private Existing byTeacher(UUID teacher) {
        return jdbc.query("""
                SELECT id,root_reference,google_account_id,version FROM storage_connections
                WHERE teacher_id=? AND provider='GOOGLE_DRIVE'
                """, (row, index) -> new Existing(row.getObject(1, UUID.class), row.getString(2), row.getString(3), row.getLong(4)),
                teacher).stream().findFirst().orElse(null);
    }

    private void lockTeacher(UUID teacher) {
        if (jdbc.query("SELECT id FROM users WHERE id=? AND role='TEACHER' AND status='ACTIVE' FOR UPDATE",
                (row, index) -> row.getObject(1, UUID.class), teacher).isEmpty()) throw missing();
    }

    private String randomValue() {
        byte[] value = new byte[32];
        random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String digest(String value) { return HexFormat.of().formatHex(hash(value)); }

    private static byte[] hash(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static ApiException missing() { return new ApiException(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy kho."); }
    private static ApiException unavailable() { return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "Kho chưa khả dụng."); }
    private static ApiException reconnect() { return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DRIVE_RECONNECT_REQUIRED", "Google Drive đã ngắt quyền. Cô kết nối lại trong Cài đặt tài khoản."); }

    record Credential(String access, String folder) {}
    private record StoredCredential(UUID teacher, String folder, String encrypted, String version) {}
    private record Existing(UUID id, String folder, String account, long version) {}
}
