package edu.studytime.badge;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 连续轮次规划（纯函数，便于单元测试）。
 *
 * <p>规则来源：业务规则 §4 —— 补评可能把原先分开的轮次连起来，
 * 需要按自然日重算受影响区间；合并时选择最早的既有轮为根并保留其规则版本，
 * 组内已有任意奖章不再新增，历史奖章不删除。</p>
 */
public final class BadgeStreakPlanner {

    /** 连续自然日区间。 */
    public record DateRange(LocalDate first, LocalDate last) {

        public DateRange {
            if (first == null || last == null || first.isAfter(last)) {
                throw new IllegalArgumentException("日期范围不合法");
            }
        }

        public int days() {
            return (int) ChronoUnit.DAYS.between(first, last) + 1;
        }

        /** 是否重叠或相邻（相差 1 天以内视为同一轮）。 */
        public boolean touches(DateRange other) {
            return !first.isAfter(other.last.plusDays(1)) && !last.isBefore(other.first.minusDays(1));
        }
    }

    /** 数据库中的规范根。 */
    public record ExistingStreak(long id, LocalDate firstDate, LocalDate lastDate, long ruleVersionId) {

        public DateRange range() {
            return new DateRange(firstDate, lastDate);
        }
    }

    /** 合并动作：rootStreakId 为空表示新建；absorbedStreakIds 为被并入根的旧轮次。 */
    public record Target(Long rootStreakId, Long rootRuleVersionId, DateRange range,
                         List<Long> absorbedStreakIds) {
    }

    private BadgeStreakPlanner() {
    }

    /** 把学习日按自然日相邻关系分组。 */
    public static List<DateRange> group(List<LocalDate> dates) {
        List<LocalDate> sorted = dates.stream().filter(Objects::nonNull).distinct().sorted().toList();
        List<DateRange> ranges = new ArrayList<>();
        LocalDate start = null;
        LocalDate previous = null;
        for (LocalDate date : sorted) {
            if (start == null) {
                start = date;
                previous = date;
            } else if (previous != null && previous.plusDays(1).equals(date)) {
                previous = date;
            } else {
                ranges.add(new DateRange(start, previous));
                start = date;
                previous = date;
            }
        }
        if (start != null) {
            ranges.add(new DateRange(start, previous));
        }
        return ranges;
    }

    /** 计算每个新分组的合并目标；根选择「最早既有轮」，保留其规则版本。 */
    public static List<Target> plan(List<ExistingStreak> existing, List<DateRange> groups) {
        List<Target> targets = new ArrayList<>();
        Set<Long> consumed = new HashSet<>();
        for (DateRange group : groups) {
            List<ExistingStreak> matched = existing.stream()
                    .filter(streak -> !consumed.contains(streak.id()))
                    .filter(streak -> streak.range().touches(group))
                    .sorted(Comparator.comparing(ExistingStreak::firstDate).thenComparingLong(ExistingStreak::id))
                    .toList();
            if (matched.isEmpty()) {
                targets.add(new Target(null, null, group, List.of()));
                continue;
            }
            ExistingStreak root = matched.get(0);
            LocalDate first = group.first();
            LocalDate last = group.last();
            List<Long> absorbed = new ArrayList<>();
            for (ExistingStreak streak : matched) {
                consumed.add(streak.id());
                first = first.isBefore(streak.firstDate()) ? first : streak.firstDate();
                last = last.isAfter(streak.lastDate()) ? last : streak.lastDate();
                if (streak.id() != root.id()) {
                    absorbed.add(streak.id());
                }
            }
            targets.add(new Target(root.id(), root.ruleVersionId(), new DateRange(first, last), absorbed));
        }
        return targets;
    }
}
