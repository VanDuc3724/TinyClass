package com.tinyclass.storage;

import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Component
class DriveTokenCipher {
    static final String VERSION = "v1";
    private static final int NONCE_LENGTH = 12;
    private final SecureRandom random = new SecureRandom();
    private final DriveSettings settings;

    DriveTokenCipher(DriveSettings settings) { this.settings = settings; }

    String encrypt(UUID teacher, String refreshToken) {
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(nonce);
        try {
            byte[] encrypted = cipher(Cipher.ENCRYPT_MODE, teacher, nonce).doFinal(refreshToken.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length + encrypted.length)
                    .put(nonce).put(encrypted).array());
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Could not encrypt Drive token", failure);
        }
    }

    String decrypt(UUID teacher, String ciphertext, String version) {
        if (!VERSION.equals(version)) throw new IllegalStateException("Unsupported Drive token key version");
        var encoded = ByteBuffer.wrap(Base64.getDecoder().decode(ciphertext));
        if (encoded.remaining() <= NONCE_LENGTH + 16) throw new IllegalStateException("Invalid encrypted Drive token");
        byte[] nonce = new byte[NONCE_LENGTH];
        encoded.get(nonce);
        byte[] encrypted = new byte[encoded.remaining()];
        encoded.get(encrypted);
        try {
            return new String(cipher(Cipher.DECRYPT_MODE, teacher, nonce).doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Could not decrypt Drive token", failure);
        }
    }

    private Cipher cipher(int mode, UUID teacher, byte[] nonce) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(settings.tokenKey, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("tinyclass:drive:" + VERSION + ":" + teacher).getBytes(StandardCharsets.UTF_8));
        return cipher;
    }
}
