package com.dipxinh.shared.util;

/**
 * Central HTML escaper for transactional email templates.
 */
public final class HtmlEscapeUtils {

    private HtmlEscapeUtils() {}

    public static String escapeHtml(String raw) {
        if (raw == null) {
            return "";
        }
        return raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;");
    }
}
