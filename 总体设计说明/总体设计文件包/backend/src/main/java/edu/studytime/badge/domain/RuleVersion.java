package edu.studytime.badge.domain;

import java.time.Instant;

/** 不可变规则版本（badge_rule_version）。 */
public record RuleVersion(long id, int consecutiveDays, String name, String description,
                          long createdBy, Instant createdAt) {
}
