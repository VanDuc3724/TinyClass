package com.tinyclass.family;

import com.tinyclass.auth.UserAccountRepository;
import com.tinyclass.auth.UserPrincipal;
import com.tinyclass.auth.google.RecentAuthentication;
import com.tinyclass.common.api.ApiException;
import com.tinyclass.common.api.ApiResponse;
import com.tinyclass.family.ChildPrivacyService.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ChildPrivacyController {
    private final ChildPrivacyService service;
    private final RecentAuthentication recent;
    private final UserAccountRepository users;

    public ChildPrivacyController(ChildPrivacyService service, RecentAuthentication recent, UserAccountRepository users) {
        this.service = service;
        this.recent = recent;
        this.users = users;
    }

    @GetMapping("/family/children/{child}/privacy")
    ApiResponse<Status> status(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child) {
        return ApiResponse.of(service.status(actor.id(), child));
    }

    @PutMapping("/family/children/{child}/privacy/consent")
    ApiResponse<Status> consent(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child,
            @Valid @RequestBody ConsentInput input) {
        return ApiResponse.of(service.update(actor.id(), child, input));
    }

    @PostMapping("/family/children/{child}/privacy/withdrawals")
    ApiResponse<Boolean> withdraw(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child, HttpServletRequest request) {
        consumeRecent(actor, request);
        service.withdraw(actor.id(), child);
        return ApiResponse.of(true);
    }

    @PostMapping("/family/children/{child}/privacy/export")
    ResponseEntity<ApiResponse<Export>> export(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child, HttpServletRequest request) {
        consumeRecent(actor, request);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.of(service.export(actor.id(), child)));
    }

    @PostMapping("/family/children/{child}/privacy/deletion-requests")
    ApiResponse<DeletionRequest> requestDeletion(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child) {
        return ApiResponse.of(service.requestDeletion(actor.id(), child));
    }

    @GetMapping("/students/{child}/privacy/deletion-requests")
    ApiResponse<List<DeletionRequest>> requests(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child) {
        return ApiResponse.of(service.teacherRequests(actor.id(), child));
    }

    @PostMapping("/students/{child}/privacy/deletion-requests/{id}/resolution")
    ApiResponse<Boolean> resolve(@AuthenticationPrincipal UserPrincipal actor, @PathVariable UUID child, @PathVariable UUID id,
            @Valid @RequestBody Resolution input) {
        if (!service.resolve(actor.id(), child, id, input)) {
            throw new ApiException(HttpStatus.CONFLICT, "DELETION_REQUEST_UNAVAILABLE", "Yêu cầu đã được xử lý hoặc không còn khả dụng.");
        }
        return ApiResponse.of(true);
    }

    private void consumeRecent(UserPrincipal actor, HttpServletRequest request) {
        var account = users.findById(actor.id()).orElseThrow(ChildPrivacyController::reauthenticationRequired);
        try { recent.consume(request.getSession(false), account); }
        catch (ApiException missingProof) { throw reauthenticationRequired(); }
    }

    private static ApiException reauthenticationRequired() {
        return new ApiException(HttpStatus.CONFLICT, "REAUTHENTICATION_REQUIRED", "Xác thực lại tài khoản trước khi tiếp tục.");
    }
}
