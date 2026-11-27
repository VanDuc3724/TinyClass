package com.tinyclass.auth;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
public class SessionLifetime {
    private static final String REMEMBERED_UNTIL = SessionLifetime.class.getName() + ".rememberedUntil";
    private final int regularSeconds;
    private final int rememberedSeconds;

    public SessionLifetime(@Value("${server.servlet.session.timeout:30m}") String regular,
            @Value("${tinyclass.auth.remember-duration:30d}") String remembered) {
        regularSeconds = positiveSeconds(regular);
        rememberedSeconds = positiveSeconds(remembered);
        if (rememberedSeconds < regularSeconds) {
            throw new IllegalArgumentException("Remembered login duration must be at least the regular session timeout");
        }
    }

    public void start(HttpSession session, UserPrincipal principal, boolean remember) {
        if (remember && "PARENT".equals(principal.role())) {
            session.setAttribute(REMEMBERED_UNTIL, Instant.now().plusSeconds(rememberedSeconds));
            session.setMaxInactiveInterval(rememberedSeconds);
        } else {
            session.removeAttribute(REMEMBERED_UNTIL);
            session.setMaxInactiveInterval(regularSeconds);
        }
    }

    public boolean expired(HttpSession session) {
        int remaining = cookieMaxAge(session);
        if (remaining <= 0) return remaining == 0;
        session.setMaxInactiveInterval(remaining);
        return false;
    }

    public static int cookieMaxAge(HttpSession session) {
        if (session == null || !(session.getAttribute(REMEMBERED_UNTIL) instanceof Instant deadline)) return -1;
        var remaining = Duration.between(Instant.now(), deadline);
        return remaining.isNegative() || remaining.isZero() ? 0 : Math.toIntExact(remaining.toSeconds() + 1);
    }

    private static int positiveSeconds(String duration) {
        int seconds = Math.toIntExact(DurationStyle.detectAndParse(duration).toSeconds());
        if (seconds < 1) throw new IllegalArgumentException("Session duration must be positive");
        return seconds;
    }
}
