package edu.studytime.badge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import edu.studytime.badge.BadgeStreakPlanner.DateRange;
import edu.studytime.badge.BadgeStreakPlanner.ExistingStreak;
import edu.studytime.badge.BadgeStreakPlanner.Target;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BadgeStreakPlannerTest {

    private static LocalDate d(String text) {
        return LocalDate.parse(text);
    }

    @Test
    void groupsConsecutiveDaysOnly() {
        List<DateRange> groups = BadgeStreakPlanner.group(List.of(
                d("2026-12-01"), d("2026-12-02"), d("2026-12-03"),
                d("2026-12-05"), d("2026-12-05"), d("2026-12-08")));
        assertEquals(3, groups.size());
        assertEquals(d("2026-12-01"), groups.get(0).first());
        assertEquals(d("2026-12-03"), groups.get(0).last());
        assertEquals(3, groups.get(0).days());
        assertEquals(d("2026-12-05"), groups.get(1).first());
        assertEquals(1, groups.get(1).days());
        assertEquals(d("2026-12-08"), groups.get(2).first());
    }

    @Test
    void createsNewStreakWhenNoExisting() {
        List<Target> targets = BadgeStreakPlanner.plan(List.of(), BadgeStreakPlanner.group(List.of(
                d("2026-12-01"), d("2026-12-02"))));
        assertEquals(1, targets.size());
        assertNull(targets.get(0).rootStreakId());
        assertEquals(d("2026-12-02"), targets.get(0).range().last());
    }

    @Test
    void mergesAdjacentStreakIntoEarlierRoot() {
        List<ExistingStreak> existing = List.of(
                new ExistingStreak(10L, d("2026-11-20"), d("2026-11-22"), 1L),
                new ExistingStreak(11L, d("2026-11-23"), d("2026-11-26"), 2L));
        List<Target> targets = BadgeStreakPlanner.plan(existing, BadgeStreakPlanner.group(List.of(
                d("2026-11-23"), d("2026-11-24"), d("2026-11-25"), d("2026-11-26"))));
        assertEquals(1, targets.size());
        Target target = targets.get(0);
        assertEquals(10L, target.rootStreakId());
        assertEquals(1L, target.rootRuleVersionId());
        assertEquals(List.of(11L), target.absorbedStreakIds());
        assertEquals(d("2026-11-20"), target.range().first());
        assertEquals(d("2026-11-26"), target.range().last());
    }

    @Test
    void doesNotMergeWhenGapExists() {
        List<ExistingStreak> existing = List.of(
                new ExistingStreak(10L, d("2026-11-20"), d("2026-11-22"), 1L));
        List<Target> targets = BadgeStreakPlanner.plan(existing, BadgeStreakPlanner.group(List.of(
                d("2026-11-24"), d("2026-11-25"))));
        assertEquals(1, targets.size());
        assertNull(targets.get(0).rootStreakId());
    }

    @Test
    void rejectsInvalidRange() {
        assertThrows(IllegalArgumentException.class, () -> new DateRange(d("2026-12-02"), d("2026-12-01")));
    }

    @Test
    void failedGapStillTreatsDayBoundary() {
        List<DateRange> groups = BadgeStreakPlanner.group(List.of(d("2026-11-30"), d("2026-12-01")));
        assertEquals(1, groups.size());
        assertEquals(2, groups.get(0).days());
        assertTrue(groups.get(0).touches(new DateRange(d("2026-12-02"), d("2026-12-03"))));
    }
}
