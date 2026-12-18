package com.dipxinh.shared.util;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public final class BankAccountUtils {

    private BankAccountUtils() {}

    public static boolean isConfigured(ObjectMapper objectMapper, String bankAccountInfoJson) {
        if (bankAccountInfoJson == null || bankAccountInfoJson.isBlank()) {
            return false;
        }
        try {
            JsonNode node = objectMapper.readTree(bankAccountInfoJson);
            String bankName = node.path("bankName").asString("").trim();
            String accountNumber = node.path("accountNumber").asString("").trim();
            return !bankName.isEmpty() && !accountNumber.isEmpty();
        } catch (Exception ex) {
            return false;
        }
    }
}
