package com.tinyclass.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Base64;

@Component
class DriveSettings {
    static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    static final String CALLBACK = "/api/v1/storage-connections/drive/callback";

    final boolean enabled;
    final String clientId;
    final String clientSecret;
    final String callback;
    final URI authorization;
    final URI token;
    final URI api;
    final byte[] tokenKey;

    DriveSettings(@Value("${tinyclass.drive.enabled:${TINYCLASS_GOOGLE_DRIVE_ENABLED:false}}") boolean enabled,
            @Value("${tinyclass.drive.client-id:${TINYCLASS_GOOGLE_DRIVE_CLIENT_ID:}}") String clientId,
            @Value("${tinyclass.drive.client-secret:${TINYCLASS_GOOGLE_DRIVE_CLIENT_SECRET:}}") String clientSecret,
            @Value("${tinyclass.drive.token-key:${TINYCLASS_GOOGLE_DRIVE_TOKEN_KEY:}}") String tokenKey,
            @Value("${tinyclass.public-url:}") String publicUrl,
            @Value("${tinyclass.drive.authorization-uri:https://accounts.google.com/o/oauth2/v2/auth}") String authorization,
            @Value("${tinyclass.drive.token-uri:https://oauth2.googleapis.com/token}") String token,
            @Value("${tinyclass.drive.api-base:https://www.googleapis.com}") String api) {
        this.enabled = enabled;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.authorization = endpoint(authorization);
        this.token = endpoint(token);
        this.api = endpoint(api);
        this.callback = enabled ? endpoint(publicUrl).toString().replaceAll("/+$", "") + CALLBACK : "";
        this.tokenKey = enabled ? Base64.getDecoder().decode(tokenKey) : null;
        if (enabled && (clientId.isBlank() || clientSecret.isBlank() || this.tokenKey.length != 32)) {
            throw new IllegalStateException("Google Drive requires a separate OAuth client and a base64-encoded 32-byte token key");
        }
    }

    private static URI endpoint(String value) {
        URI uri = URI.create(value);
        boolean loopback = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme()) && loopback))) {
            throw new IllegalStateException("Google Drive requires HTTPS endpoints or loopback endpoints for testing");
        }
        return uri;
    }
}
