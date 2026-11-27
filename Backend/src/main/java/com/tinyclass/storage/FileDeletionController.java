package com.tinyclass.storage;

import com.tinyclass.auth.UserPrincipal;
import com.tinyclass.common.api.ApiResponse;
import com.tinyclass.common.web.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
class FileDeletionController {
    private final FileDeletionService deletion;

    FileDeletionController(FileDeletionService deletion) {
        this.deletion = deletion;
    }

    @DeleteMapping("/api/v1/files/{id}")
    ApiResponse<Boolean> delete(@AuthenticationPrincipal UserPrincipal user, @PathVariable UUID id,
            @RequestParam long version, HttpServletRequest request) {
        deletion.delete(user.id(), id, version, (String) request.getAttribute(RequestIdFilter.ATTRIBUTE));
        return ApiResponse.of(true);
    }
}
