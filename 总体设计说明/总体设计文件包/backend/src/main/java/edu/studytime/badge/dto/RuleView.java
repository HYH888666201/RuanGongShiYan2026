package edu.studytime.badge.dto;

/** 规则版本视图（下发到页面，不包含内部字段）。 */
public record RuleView(long ruleVersionId, int consecutiveDays, String name, String description) {
}
