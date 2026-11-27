package com.tinyclass.communication;

import com.tinyclass.auth.AccountMailer;
import com.tinyclass.auth.UserPrincipal;
import com.tinyclass.common.api.ApiException;
import com.tinyclass.common.api.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/family/notification-preferences")
class ParentNotificationPreferencesController {
    private final JdbcTemplate jdbc;
    private final AccountMailer mail;

    ParentNotificationPreferencesController(JdbcTemplate jdbc, AccountMailer mail) {
        this.jdbc = jdbc;
        this.mail = mail;
    }

    @GetMapping
    ApiResponse<Preferences> get(@AuthenticationPrincipal UserPrincipal parent) {
        var stored = jdbc.queryForObject("""
                select coalesce(p.email_enabled, false) as email_enabled,
                       u.email_verified_at is not null as verified
                from users u left join parent_notification_preferences p on p.user_id = u.id
                where u.id = ?
                """, (row, index) -> new Preferences(row.getBoolean("email_enabled"), row.getBoolean("verified")),
                parent.id());
        return ApiResponse.of(new Preferences(stored.emailEnabled(), stored.emailAvailable() && mail.notificationAvailable()));
    }

    @PutMapping
    @Transactional
    ApiResponse<Preferences> update(@AuthenticationPrincipal UserPrincipal parent, @Valid @RequestBody UpdatePreferences input) {
        boolean enabled = input.emailEnabled();
        boolean verified = Boolean.TRUE.equals(jdbc.queryForObject(
                "select email_verified_at is not null from users where id = ?", Boolean.class, parent.id()));
        boolean mailAvailable = mail.notificationAvailable();
        if (enabled && !verified) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_VERIFICATION_REQUIRED", "Xác minh email trước khi bật thông báo.");
        }
        if (enabled && !mailAvailable) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_UNAVAILABLE", "Gửi email hiện chưa khả dụng.");
        }
        jdbc.update("""
                insert into parent_notification_preferences(user_id, email_enabled) values (?, ?)
                on conflict (user_id) do update
                set email_enabled = excluded.email_enabled,
                    delivery_version = parent_notification_preferences.delivery_version + 1
                where parent_notification_preferences.email_enabled is distinct from excluded.email_enabled
                """, parent.id(), enabled);
        if (!enabled) {
            jdbc.update("""
                    update account_mail_outbox o set next_attempt_at = 'infinity'
                    from notifications n where o.notification_id = n.id and n.recipient_user_id = ?
                    """, parent.id());
        }
        return ApiResponse.of(new Preferences(enabled, verified && mailAvailable));
    }

    record Preferences(boolean emailEnabled, boolean emailAvailable) {}
    record UpdatePreferences(@NotNull Boolean emailEnabled) {}
}
