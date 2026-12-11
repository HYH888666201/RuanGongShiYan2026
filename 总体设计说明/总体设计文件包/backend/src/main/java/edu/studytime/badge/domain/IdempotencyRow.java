package edu.studytime.badge.domain;

/** 规则版本创建的幂等记录（idempotency_record）。 */
public record IdempotencyRow(String requestHash, String responseJson) {
}
