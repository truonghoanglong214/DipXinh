package com.dipxinh.shared.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Generates high-entropy public tracking tokens and computes constant-time SHA-256 hex hashes.
 */
public final class TrackingTokenUtils {

    private static final SecureRandom RANDOM = new SecureRandom();

    private TrackingTokenUtils() {}

    public static String generateRawToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return null;
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.trim().getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    public static boolean matchesHash(String rawToken, String expectedHash) {
        if (rawToken == null || rawToken.isBlank() || expectedHash == null || expectedHash.isBlank()) {
            return false;
        }
        String candidateHash = sha256Hex(rawToken);
        if (candidateHash == null) {
            return false;
        }
        return MessageDigest.isEqual(
            candidateHash.getBytes(StandardCharsets.US_ASCII),
            expectedHash.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII)
        );
    }
}
