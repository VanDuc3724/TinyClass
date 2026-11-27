package com.tinyclass.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountMailQueue {
    static final int MAX_ATTEMPTS = 6;
    private static final int NONCE_BYTES = 12;
    private static final String ELIGIBLE_NOTIFICATION = """
            from notifications n
            join users u on u.id = n.recipient_user_id
            join parent_notification_preferences p on p.user_id = u.id
            join student_guardians g on g.guardian_user_id = u.id and g.student_id = n.related_student_id
            where n.id = o.notification_id and n.created_at > now() - interval '1 day'
              and u.status = 'ACTIVE' and u.role = 'PARENT' and u.email_verified_at is not null
              and p.email_enabled and p.delivery_version = o.notification_delivery_version and g.status = 'ACTIVE'
            """;
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public AccountMailQueue(JdbcTemplate jdbc, JsonMapper json,
            @Value("${tinyclass.mail.enabled:false}") boolean enabled,
            @Value("${tinyclass.mail.outbox-key:}") String encodedKey) {
        this.jdbc = jdbc;
        this.json = json;
        this.key = enabled ? readKey(encodedKey) : null;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(UUID tokenId, Message message) {
        jdbc.update("insert into account_mail_outbox(id, auth_token_id, payload) values (?, ?, ?)",
                tokenId, tokenId, encrypt(tokenId, message));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueNotification(UUID notificationId, long deliveryVersion, Message message) {
        jdbc.update("""
                insert into account_mail_outbox(id, notification_id, notification_delivery_version, payload)
                values (?, ?, ?, ?)
                on conflict (notification_id) do nothing
                """, notificationId, notificationId, deliveryVersion, encrypt(notificationId, message));
    }

    private byte[] encrypt(UUID id, Message message) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] ciphertext = cipher(Cipher.ENCRYPT_MODE, id, nonce).doFinal(json.writeValueAsBytes(message));
            byte[] payload = Arrays.copyOf(nonce, nonce.length + ciphertext.length);
            System.arraycopy(ciphertext, 0, payload, nonce.length, ciphertext.length);
            return payload;
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not encrypt queued account email", exception);
        }
    }

    // Claim commits before SMTP starts. The lease makes claims recoverable after a worker exits.
    Optional<Claim> claim() {
        return jdbc.query("""
                with due as (
                    select o.id
                      from account_mail_outbox o
                     where o.next_attempt_at <= now() and o.attempts < ?
                       and (
                           exists (
                               select 1 from auth_tokens t join users u on u.id = t.user_id
                               where t.id = o.auth_token_id and t.consumed_at is null
                                 and t.expires_at > now() and u.status = 'ACTIVE'
                           ) or exists (select 1
                """ + ELIGIBLE_NOTIFICATION + """
                           )
                       )
                     order by o.next_attempt_at, o.id
                     limit 1
                     for update of o skip locked
                )
                update account_mail_outbox o
                   set attempts = o.attempts + 1, next_attempt_at = now() + interval '2 minutes'
                  from due where o.id = due.id
                returning o.id, o.payload, o.attempts, o.notification_id is not null as notification
                """, (row, index) -> new Claim(row.getObject("id", UUID.class),
                row.getBytes("payload"), row.getInt("attempts"), row.getBoolean("notification")), MAX_ATTEMPTS).stream().findFirst();
    }

    Message message(Claim claim) {
        byte[] payload = claim.payload();
        try {
            byte[] plaintext = cipher(Cipher.DECRYPT_MODE, claim.id(), Arrays.copyOf(payload, NONCE_BYTES))
                    .doFinal(payload, NONCE_BYTES, payload.length - NONCE_BYTES);
            return json.readValue(plaintext, Message.class);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Could not decrypt queued account email", exception);
        }
    }

    boolean notificationStillEligible(Claim claim, String recipient) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (
                    select 1 from account_mail_outbox o
                    where o.id = ? and o.attempts = ? and o.next_attempt_at <> 'infinity'
                      and exists (select 1
                """ + ELIGIBLE_NOTIFICATION + " and u.email = ?))", Boolean.class, claim.id(), claim.attempts(), recipient));
    }

    void retry(Claim claim) {
        long delaySeconds = 15L << (claim.attempts() - 1);
        jdbc.update("""
                update account_mail_outbox set next_attempt_at = now() + ? * interval '1 second'
                 where id = ? and attempts = ? and next_attempt_at <> 'infinity'
                """, delaySeconds, claim.id(), claim.attempts());
    }

    void remove(Claim claim) {
        if (claim.notification()) {
            jdbc.update("update account_mail_outbox set next_attempt_at = 'infinity' where id = ? and attempts = ?",
                    claim.id(), claim.attempts());
            return;
        }
        jdbc.update("delete from account_mail_outbox where auth_token_id = ? and attempts = ?",
                claim.id(), claim.attempts());
    }

    void prune() {
        jdbc.update("""
                delete from account_mail_outbox o using auth_tokens t, users u
                 where o.auth_token_id = t.id and u.id = t.user_id
                   and (t.consumed_at is not null or t.expires_at <= now() or u.status <> 'ACTIVE'
                        or (o.attempts >= ? and o.next_attempt_at <= now()))
                """, MAX_ATTEMPTS);
    }

    private Cipher cipher(int mode, UUID id, byte[] nonce) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(id.toString().getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    private static SecretKeySpec readKey(String encoded) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("The account mail outbox requires a Base64-encoded 32-byte key");
        }
        if (bytes.length != 32) {
            throw new IllegalArgumentException("The account mail outbox requires a Base64-encoded 32-byte key");
        }
        return new SecretKeySpec(bytes, "AES");
    }

    record Message(String recipient, String subject, String body) {}
    record Claim(UUID id, byte[] payload, int attempts, boolean notification) {}
}
