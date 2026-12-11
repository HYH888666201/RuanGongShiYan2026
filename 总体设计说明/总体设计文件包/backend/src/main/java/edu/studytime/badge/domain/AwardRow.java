package edu.studytime.badge.domain;

import java.time.Instant;

/** 奖章（badge_award）：名称、说明、连续天数均为颁发时快照。 */
public record AwardRow(long id, long streakId, long userId, long ruleVersionId,
                       String nameSnapshot, String descriptionSnapshot, int daysSnapshot,
                       Instant awardedAt) {
}
