package com.tinyclass.auth;

import com.tinyclass.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;

@Service
public class ParentAccessVerification {
    private static final String PURPOSE = "CHILD_MODE_UNLOCK";
    private static final int CODE_TTL_SECONDS = 600;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccountRepository users;
    private final AuthTokenRepository tokens;
    private final AccountMailer mail;
    private final EmailCooldown cooldown;

    public ParentAccessVerification(UserAccountRepository users, AuthTokenRepository tokens,
            AccountMailer mail, EmailCooldown cooldown) {
        this.users = users;
        this.tokens = tokens;
        this.mail = mail;
        this.cooldown = cooldown;
    }

    @Transactional
    public UUID sendCode(UserPrincipal parent, String sessionId) {
        var user = googleOnlyParent(parent);
        mail.requireAvailable();
        if (!cooldown.allow(user.getEmail())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EMAIL_COOLDOWN",
                    "Vui lòng chờ một phút trước khi yêu cầu mã mới.");
        }

        var challengeId = UUID.randomUUID();
        String code = String.format(Locale.ROOT, "%08d", RANDOM.nextInt(100_000_000));
        tokens.findByUserIdAndPurposeAndConsumedAtIsNull(user.getId(), PURPOSE).forEach(AuthToken::consume);
        var token = tokens.saveAndFlush(new AuthToken(user.getId(), PURPOSE, binding(parent, sessionId, challengeId, code), CODE_TTL_SECONDS));
        mail.enqueue(token, user.getEmail(), "TinyClass — Xác nhận mở trang phụ huynh",
                "Mã xác nhận của bạn là " + code + ". Mã có hiệu lực 10 phút. Chỉ nhập mã này trong TinyClass.");
        return challengeId;
    }

    @Transactional
    public void verifyCode(UserPrincipal parent, String sessionId, UUID challengeId, String code) {
        var user = googleOnlyParent(parent);
        var token = tokens.findByTokenHash(SecretTokens.hash(binding(parent, sessionId, challengeId, code)))
                .filter(value -> value.getUserId().equals(user.getId()) && PURPOSE.equals(value.getPurpose()) && value.usable())
                .orElseThrow(ParentAccessVerification::invalid);
        token.consume();
    }

    private UserAccount googleOnlyParent(UserPrincipal parent) {
        return users.lockById(parent.id())
                .filter(user -> "PARENT".equals(user.getRole()) && "ACTIVE".equals(user.getStatus())
                        && user.getCredentialVersion() == parent.credentialVersion()
                        && user.getEmailVerifiedAt() != null && user.getPasswordHash() == null)
                .orElseThrow(ParentAccessVerification::invalid);
    }

    static ApiException invalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS",
                "Mã xác nhận chưa chính xác hoặc đã hết hiệu lực.");
    }

    private static String binding(UserPrincipal parent, String sessionId, UUID challengeId, String code) {
        return parent.id() + ":" + parent.credentialVersion() + ":" + sessionId + ":" + challengeId + ":" + code;
    }
}
