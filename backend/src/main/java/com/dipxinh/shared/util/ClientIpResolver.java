package com.dipxinh.shared.util;

/**
 * Resolves the effective client IP from forwarded headers with safe fallback to remote address.
 */
public final class ClientIpResolver {

    private ClientIpResolver() {}

    public static String resolve(String forwardedForHeader, String remoteAddr) {
        if (forwardedForHeader != null && !forwardedForHeader.isBlank()) {
            String firstHop = forwardedForHeader.split(",")[0].trim();
            if (!firstHop.isEmpty()) {
                return firstHop;
            }
        }
        return remoteAddr != null ? remoteAddr.trim() : null;
    }
}
