package edu.studytime.focus;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

record CreateTask(String title, Long subjectId, Long plannedDurationMs) {}
record StartFocus(Long taskId) {}
record ChangeFocus(Integer version) {}
record PauseFocus(String eventKey, String triggerKind, Integer version) {}
record RateFocus(JsonNode rating, Integer version) {}

enum FocusStatus { RUNNING, PAUSED, WAIT_RATING, COMPLETED, VOID }
enum PauseKind { MANUAL, VISIBILITY, PAGE_HIDE, BLUR, NAVIGATION, RECOVERY, HEARTBEAT_TIMEOUT }

record TaskRow(long id, long subjectId, String title, long plannedDurationMs, LocalDateTime createdAt) {}
record TaskView(long id, long subjectId, String title, long plannedDurationMs, Instant createdAt) {}
record FocusRow(long id, long taskId, long subjectId, long plannedDurationMs, FocusStatus status,
                LocalDateTime startedAt, LocalDateTime timerEndedAt, LocalDateTime completedAt,
                Integer rating, long effectiveTotalMs, int pauseCount, long pauseTotalMs,
                String voidReason, LocalDate badgeDate, int version, LocalDateTime lastSeenAt) {}
record SegmentRow(int seq, LocalDateTime startedAt, LocalDateTime endedAt) {}
record PauseRow(int seq, LocalDateTime startedAt) {}
record DayTotal(LocalDate businessDate, long effectiveMs) {}
record RequestRecord(String requestHash, String responseJson) {}
record ReminderRow(LocalDate businessDate, LocalDateTime triggeredAt, LocalDateTime popupShownAt) {}
record ReminderView(LocalDate businessDate, Instant triggeredAt, Instant popupShownAt) {}
record RestRow(LocalDateTime startedAt, LocalDateTime endsAt) {}
record RestView(Instant startedAt, Instant endsAt) {}
record FocusView(long id, long taskId, long subjectId, long plannedDurationMs, FocusStatus status,
                 Instant startedAt, Instant timerEndedAt, Instant completedAt, Integer rating,
                 long effectiveTotalMs, long remainingMs, int pauseCount, long pauseTotalMs,
                 String voidReason, LocalDate badgeDate, int version, List<DayTotal> dayTotals) {}
