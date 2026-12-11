package edu.studytime.badge.dto;

import java.time.LocalDate;

/**
 * 当前连续轮次视图。
 *
 * <p>学生页面区分 latestRule 与 currentStreak.rule：这里返回该轮开始时的规则版本，
 * 不随新规则修改而变化。</p>
 */
public record StreakView(long streakId, LocalDate firstDate, LocalDate lastDate, int days, RuleView rule) {
}
