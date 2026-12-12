package edu.studytime.badge.dto;

import java.time.Instant;

/** 历史奖章视图：名称、说明、连续天数为颁发时快照。 */
public record AwardView(long awardId, long streakId, long ruleVersionId, String name,
                        String description, int consecutiveDays, Instant awardedAt) {
}
