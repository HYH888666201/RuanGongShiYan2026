package edu.studytime.badge.dto;

import java.util.List;

/** GET /api/v1/student/badges 的数据体（本人勋章与规则快照）。 */
public record StudentBadgesResponse(RuleView latestRule, StreakView currentStreak, List<AwardView> awards) {
}
