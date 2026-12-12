package edu.studytime.focus;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class FocusRolloverTest {
    @Test
    void preservesMillisecondsAndExcludesPauseAcrossMidnight() {
        var totals = FocusService.splitDays(List.of(
                new SegmentRow(1, LocalDateTime.parse("2026-12-07T15:59:30"),
                        LocalDateTime.parse("2026-12-07T16:00:00.500")),
                new SegmentRow(2, LocalDateTime.parse("2026-12-07T16:05:00"),
                        LocalDateTime.parse("2026-12-07T16:05:30.200"))));
        assertThat(totals).containsEntry(LocalDate.parse("2026-12-07"), 30_000L)
                .containsEntry(LocalDate.parse("2026-12-08"), 30_700L);
    }
}
