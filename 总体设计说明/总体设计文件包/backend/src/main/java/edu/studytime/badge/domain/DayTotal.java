package edu.studytime.badge.domain;

import java.time.LocalDate;

/** 按自然日拆分的有效明细（只读）：跨日归属比较原始毫秒。 */
public record DayTotal(long sessionId, LocalDate businessDate, long effectiveMs) {
}
