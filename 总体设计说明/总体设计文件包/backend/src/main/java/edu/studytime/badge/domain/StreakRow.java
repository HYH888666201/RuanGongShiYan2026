package edu.studytime.badge.domain;

import java.time.LocalDate;

/** 连续轮次（badge_streak）。merged_into_id 为空表示规范根，非空表示已并入某个根。 */
public record StreakRow(long id, long userId, LocalDate firstDate, LocalDate lastDate,
                        long ruleVersionId, Long mergedIntoId) {
}
