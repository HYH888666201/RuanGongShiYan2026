package edu.studytime.badge.dto;

import java.time.Instant;

/** 管理员可见的规则版本（含创建人与时间，不含密码等敏感信息）。 */
public record RuleVersionView(long ruleVersionId, int consecutiveDays, String name, String description,
                              long createdBy, Instant createdAt) {
}
