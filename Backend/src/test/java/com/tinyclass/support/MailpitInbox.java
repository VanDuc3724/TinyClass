package com.tinyclass.support;

import com.tinyclass.auth.SecretTokens;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;

public final class MailpitInbox {
    private static final Pattern TOKEN = Pattern.compile("#token=([A-Za-z0-9_-]{43})");

    private MailpitInbox() {}

    public static String awaitActiveToken(JdbcTemplate jdbc, String email) {
        URI uri = URI.create("http://127.0.0.1:18026/view/latest.txt?query="
                + URLEncoder.encode("to:" + email, StandardCharsets.UTF_8));
        try (var http = HttpClient.newHttpClient()) {
            return await().atMost(Duration.ofSeconds(8)).until(() -> {
                var response = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                var matcher = TOKEN.matcher(response.body());
                if (response.statusCode() != 200 || !matcher.find()) return null;
                String token = matcher.group(1);
                Boolean active = jdbc.queryForObject("""
                        select exists(select 1 from auth_tokens where token_hash = ?
                            and consumed_at is null and expires_at > now())
                        """, Boolean.class, SecretTokens.hash(token));
                return Boolean.TRUE.equals(active) ? token : null;
            }, Objects::nonNull);
        }
    }
}
