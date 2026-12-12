package edu.studytime.badge.domain;

import java.time.Instant;
import java.time.LocalDate;

/** B 模块生成的有效专注（只读）。badge_date 为 B 解析出的勋章学习日，可为空。 */
public record LearningSession(long id, long userId, Instant completedAt,
                              long effectiveTotalMs, LocalDate badgeDate) {
}
