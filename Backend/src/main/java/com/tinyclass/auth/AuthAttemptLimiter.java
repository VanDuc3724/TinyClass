package com.tinyclass.auth;

import com.tinyclass.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded, per-operation limits for the address resolved by Tomcat and any available identity. */
@Component
public class AuthAttemptLimiter {
    public enum Operation {
        SETUP, LOGIN, REGISTER, VERIFICATION_SEND, VERIFICATION_CONFIRM, RESET_REQUEST, RESET_CONFIRM,
        INVITATION_SEND, INVITATION_PREVIEW, INVITATION_ACCEPT, GOOGLE_START, REAUTHENTICATE,
        PASSWORD_SETUP_REQUEST, PASSWORD_SETUP_CONFIRM, CHILD_MODE_EMAIL_CODE, CHILD_MODE_UNLOCK
    }

    private static final int MAX_BUCKETS = 1024;
    private final Map<Bucket, ArrayDeque<Instant>> addresses = new LinkedHashMap<>(16, 0.75f, true);
    private final Map<Bucket, ArrayDeque<Instant>> identities = new LinkedHashMap<>(16, 0.75f, true);
    private final int ipLimit;
    private final int identityLimit;

    public AuthAttemptLimiter(@Value("${tinyclass.auth.attempt-limit:20}") int ipLimit,
            @Value("${tinyclass.auth.account-attempt-limit:10}") int identityLimit) {
        if (ipLimit < 1 || identityLimit < 1) {
            throw new IllegalArgumentException("Authentication attempt limits must be positive");
        }
        this.ipLimit = ipLimit;
        this.identityLimit = identityLimit;
    }

    public synchronized void check(Operation operation, String address, String... identifiers) {
        var now = Instant.now();
        check(addresses, new Bucket(operation, address), ipLimit, now);
        for (String identifier : identifiers) {
            if (identifier != null) check(identities, new Bucket(operation, SecretTokens.hash(identifier)), identityLimit, now);
        }
    }

    private void check(Map<Bucket, ArrayDeque<Instant>> attempts, Bucket key, int limit, Instant now) {
        var queue = attempts.get(key);
        if (queue == null) {
            if (attempts.size() >= MAX_BUCKETS) attempts.remove(attempts.keySet().iterator().next());
            queue = new ArrayDeque<>();
            attempts.put(key, queue);
        }
        var cutoff = now.minusSeconds(60);
        while (!queue.isEmpty() && !queue.peekFirst().isAfter(cutoff)) queue.removeFirst();
        if (queue.size() >= limit) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS",
                    "Bạn đã thử quá nhiều lần. Vui lòng chờ một phút rồi thử lại.");
        }
        queue.addLast(now);
    }

    private record Bucket(Operation operation, String key) {}
}
