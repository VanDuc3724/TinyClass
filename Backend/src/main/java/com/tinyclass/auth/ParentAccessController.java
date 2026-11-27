package com.tinyclass.auth;

import com.tinyclass.auth.AuthAttemptLimiter.Operation;
import com.tinyclass.auth.google.GoogleAccountService;
import com.tinyclass.common.api.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth/child-mode")
public class ParentAccessController {
    private final AuthAttemptLimiter limiter;
    private final GoogleAccountService accounts;
    private final ParentAccessVerification verification;

    public ParentAccessController(AuthAttemptLimiter limiter, GoogleAccountService accounts, ParentAccessVerification verification) {
        this.limiter = limiter;
        this.accounts = accounts;
        this.verification = verification;
    }

    @PostMapping("/email-code")
    @ResponseStatus(HttpStatus.ACCEPTED)
    ApiResponse<Challenge> send(@AuthenticationPrincipal UserPrincipal parent, HttpServletRequest request) {
        limiter.check(Operation.CHILD_MODE_EMAIL_CODE, request.getRemoteAddr(), parent.id().toString());
        return ApiResponse.of(new Challenge(verification.sendCode(parent, request.getSession().getId())));
    }

    @PostMapping("/unlock")
    ApiResponse<Boolean> unlock(@AuthenticationPrincipal UserPrincipal parent, @Valid @RequestBody UnlockInput input,
            HttpServletRequest request) {
        limiter.check(Operation.CHILD_MODE_UNLOCK, request.getRemoteAddr(), parent.id().toString());
        if (input.password() != null && input.challengeId() == null && input.code() == null) {
            accounts.passwordReauthenticate(parent, input.password());
        } else if (input.password() == null && input.challengeId() != null && input.code() != null) {
            verification.verifyCode(parent, request.getSession().getId(), input.challengeId(), input.code());
        } else {
            throw ParentAccessVerification.invalid();
        }
        return ApiResponse.of(true);
    }

    record Challenge(UUID challengeId) {}
    record UnlockInput(@Size(min = 1, max = 128) String password, UUID challengeId, @Pattern(regexp = "[0-9]{8}") String code) {
        @Override public String toString() { return "UnlockInput"; }
    }
}
