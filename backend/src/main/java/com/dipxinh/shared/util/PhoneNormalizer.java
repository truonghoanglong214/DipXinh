package com.dipxinh.shared.util;

import java.util.regex.Pattern;

/**
 * Canonical Vietnamese phone number normalizer and validator shared across modules.
 */
public final class PhoneNormalizer {

    private static final Pattern NON_PHONE_CHARS = Pattern.compile("[^0-9+]");
    private static final Pattern VN_PHONE_PATTERN = Pattern.compile("^0[0-9]{8,10}$");

    private PhoneNormalizer() {}

    /**
     * Normalizes raw phone input (e.g. "+84 909-123-456", "84909123456", "0909 123 456")
     * into canonical digit form starting with "0" ("0909123456").
     * Returns null when input is null or blank.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        String cleaned = NON_PHONE_CHARS.matcher(trimmed).replaceAll("");
        if (cleaned.startsWith("+84")) {
            cleaned = "0" + cleaned.substring(3);
        } else if (cleaned.startsWith("84") && cleaned.length() >= 11) {
            cleaned = "0" + cleaned.substring(2);
        }
        return cleaned.isEmpty() ? null : cleaned;
    }

    public static boolean isValidVnPhone(String normalizedOrRaw) {
        String normalized = normalize(normalizedOrRaw);
        return normalized != null && VN_PHONE_PATTERN.matcher(normalized).matches();
    }
}
