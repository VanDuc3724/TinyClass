package com.tinyclass.auth;

import com.tinyclass.common.api.ApiException;
import org.junit.jupiter.api.Test;
import static com.tinyclass.auth.AuthAttemptLimiter.Operation.*;
import static org.assertj.core.api.Assertions.*;

class AuthAttemptLimiterTests {
    @Test
    void limitsRepeatedAttemptsPerRemoteAddressWithoutBlockingOtherAddresses() {
        var limiter = new AuthAttemptLimiter(2, 2);
        limiter.check(LOGIN, "127.0.0.1"); limiter.check(LOGIN, "127.0.0.1");
        assertThatThrownBy(() -> limiter.check(LOGIN, "127.0.0.1")).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.status().value()).isEqualTo(429));
        assertThatCode(() -> limiter.check(LOGIN, "127.0.0.2")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.check(RESET_REQUEST, "127.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void accountLimitAppliesAcrossAddressesAndLeavesOtherAccountsAndOperationsAvailable() {
        var limiter = new AuthAttemptLimiter(20, 2);
        limiter.check(LOGIN, "192.0.2.1", "parent@example.test");
        limiter.check(LOGIN, "192.0.2.2", "parent@example.test");

        assertThatThrownBy(() -> limiter.check(LOGIN, "192.0.2.3", "parent@example.test"))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.status().value()).isEqualTo(429));
        assertThatCode(() -> limiter.check(LOGIN, "192.0.2.3", "another@example.test")).doesNotThrowAnyException();
        assertThatCode(() -> limiter.check(RESET_REQUEST, "192.0.2.3", "parent@example.test")).doesNotThrowAnyException();
    }
}
