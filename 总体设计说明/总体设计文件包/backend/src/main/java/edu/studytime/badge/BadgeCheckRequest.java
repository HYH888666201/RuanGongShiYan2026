package edu.studytime.badge;

import java.time.LocalDate;

/** 每日勋章检查请求（内部签名接口，I03）。 */
public record BadgeCheckRequest(String jobKey, LocalDate checkDate, String mode) {

    public static final String MODE_SCHEDULED = "SCHEDULED";
    public static final String MODE_MANUAL = "MANUAL";

    public String normalizedMode() {
        if (mode == null || mode.isBlank()) {
            return MODE_SCHEDULED;
        }
        return mode.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
