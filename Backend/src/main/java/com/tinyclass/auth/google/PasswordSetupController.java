package com.tinyclass.auth.google;

import com.tinyclass.auth.*;
import com.tinyclass.auth.AuthAttemptLimiter.Operation;
import com.tinyclass.common.api.ApiResponse;
import com.tinyclass.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class PasswordSetupController {
    private final PasswordSetupService service; private final GoogleAccountService accounts;
    private final RecentAuthentication recent; private final AuthAttemptLimiter limiter;
    public PasswordSetupController(PasswordSetupService service, GoogleAccountService accounts, RecentAuthentication recent, AuthAttemptLimiter limiter) {
        this.service = service; this.accounts = accounts; this.recent = recent; this.limiter = limiter;
    }
    @PostMapping("/password-setup-requests")
    ApiResponse<Boolean> request(@AuthenticationPrincipal UserPrincipal actor, HttpServletRequest request) {
        limiter.check(Operation.PASSWORD_SETUP_REQUEST, request.getRemoteAddr(), actor.id().toString());
        return ApiResponse.of(service.request(actor.id(), recent.consume(request.getSession(false), accounts.activeUser(actor.id()))));
    }
    @PostMapping("/password-setups")
    ApiResponse<Boolean> confirm(@AuthenticationPrincipal UserPrincipal actor, @Valid @RequestBody AccountRecoveryService.ResetInput input,
            HttpServletRequest request, HttpServletResponse response) {
        limiter.check(Operation.PASSWORD_SETUP_CONFIRM, request.getRemoteAddr(), actor.id().toString(), input.token());
        boolean done = service.confirm(actor.id(), input, (String) request.getAttribute(RequestIdFilter.ATTRIBUTE));
        new SecurityContextLogoutHandler().logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        return ApiResponse.of(done);
    }
}
