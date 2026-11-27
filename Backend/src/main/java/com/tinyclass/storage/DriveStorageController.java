package com.tinyclass.storage;

import com.tinyclass.auth.UserPrincipal;
import com.tinyclass.common.api.ApiResponse;
import com.tinyclass.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/storage-connections")
class DriveStorageController {
    private final DriveConnections service;

    DriveStorageController(DriveConnections service) { this.service = service; }

    @GetMapping("/drive")
    ApiResponse<Settings> settings() { return ApiResponse.of(new Settings(service.enabled())); }

    @PostMapping("/drive/connect")
    ApiResponse<Authorization> connect(@AuthenticationPrincipal UserPrincipal user, HttpServletRequest request) {
        return ApiResponse.of(new Authorization(service.authorize(user.id(), request.getSession().getId()).toString()));
    }

    @GetMapping("/drive/callback")
    ResponseEntity<Void> callback(@AuthenticationPrincipal UserPrincipal user, HttpServletRequest request,
            @RequestParam(required = false) String state, @RequestParam(required = false) String code,
            @RequestParam(required = false) String error) {
        var session = request.getSession(false);
        String result = service.callback(user.id(), session == null ? null : session.getId(), state, code, error, trace(request));
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(URI.create("/teacher/account?drive=" + result + "#storage"))
                .cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").build();
    }

    @PostMapping("/drive/disconnect")
    ApiResponse<Boolean> disconnect(@AuthenticationPrincipal UserPrincipal user, HttpServletRequest request) {
        service.disconnect(user.id(), trace(request));
        return ApiResponse.of(true);
    }

    @PostMapping("/{id}/default")
    ApiResponse<Boolean> selectDefault(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id, HttpServletRequest request) {
        service.selectDefault(user.id(), id, trace(request));
        return ApiResponse.of(true);
    }

    private String trace(HttpServletRequest request) { return (String) request.getAttribute(RequestIdFilter.ATTRIBUTE); }

    record Settings(boolean enabled) {}
    record Authorization(String authorizationUrl) {}
}
