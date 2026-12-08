package edu.studytime.focus;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.studytime.common.ApiException;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FocusService {
    private static final long MINIMUM_MS = 15 * 60_000L;
    private static final long MAXIMUM_MS = 45 * 60_000L;
    private static final long DEFAULT_MS = 25 * 60_000L;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final String REST_ATTRIBUTE = FocusService.class.getName() + ".rest";

    private final FocusMapper db;
    private final ObjectMapper json;
    private final long leaseMs;
    private final Clock clock;

    FocusService(FocusMapper db, ObjectMapper json, ObjectProvider<Clock> clock,
                 @Value("${studytime.focus.heartbeat-timeout-ms:25000}") long leaseMs) {
        if (leaseMs < 6000) throw new IllegalArgumentException("Focus lease must allow the foreground heartbeat.");
        this.db = db;
        this.json = json;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
        this.leaseMs = leaseMs;
    }

    long student(String username) {
        if (username == null) throw error(401, "UNAUTHENTICATED", "请先登录。");
        Long id = db.studentId(username);
        if (id == null) throw error(403, "FORBIDDEN", "仅启用的学生账号可使用任务与专注。");
        return id;
    }

    @Transactional
    public TaskView createTask(long user, CreateTask input) {
        String title = input.title() == null ? "" : input.title().strip();
        if (title.isEmpty() || title.length() > 100) throw bad("任务名称应为 1–100 字。");
        if (input.subjectId() == null || input.subjectId() <= 0 || db.enabledSubject(input.subjectId()) == 0) {
            throw bad("请选择已启用的科目。");
        }
        long duration = input.plannedDurationMs() == null ? DEFAULT_MS : input.plannedDurationMs();
        if (duration < MINIMUM_MS || duration > MAXIMUM_MS) throw bad("专注时长应为 15–45 分钟。");
        db.insertTask(user, input.subjectId(), title, duration, now());
        return taskView(db.task(user, db.insertedId()));
    }

    List<TaskView> tasks(long user) {
        return db.tasks(user).stream().map(FocusService::taskView).toList();
    }

    @Transactional
    public FocusView active(long user, boolean recover) {
        FocusRow row = db.active(user);
        if (row == null) return null;
        LocalDateTime time = now();
        return view(settle(user, row, time, recover), time, false);
    }

    @Transactional
    public FocusView start(long user, StartFocus input, String key, HttpSession browser) {
        if (input.taskId() == null || input.taskId() <= 0) throw bad("请选择有效的任务。");
        lockUser(user);
        String digest = digest(input.taskId().toString());
        FocusView prior = replay(user, "FOCUS_START", key, digest);
        if (prior != null) return prior;
        LocalDateTime time = now();
        RestView rest = (RestView) browser.getAttribute(REST_ATTRIBUTE);
        if (rest != null && rest.endsAt().isAfter(instant(time))) {
            throw error(409, "REST_ACTIVE", "请在休息结束后手动开始专注。");
        }
        FocusRow active = db.active(user);
        if (active != null && settle(user, active, time, false).status() != FocusStatus.VOID) {
            throw error(409, "ACTIVE_FOCUS", "请先处理当前专注或提交自评。");
        }
        TaskRow task = db.task(user, input.taskId());
        if (task == null) throw missing("任务不存在。");
        if (db.enabledSubject(task.subjectId()) == 0) throw bad("任务科目已停用。");
        db.insertSession(user, task, time);
        long id = db.insertedId();
        db.openSegment(id, 1, time);
        FocusView result = view(db.session(user, id), time, false);
        remember(user, "FOCUS_START", key, digest, result, time);
        return result;
    }

    @Transactional
    public FocusView pause(long user, long id, PauseFocus input) {
        validateKey(input.eventKey());
        PauseKind kind = pauseKind(input.triggerKind());
        FocusRow row = locked(user, id);
        LocalDateTime time = now();
        if (db.seenPause(id, input.eventKey()) != 0 || row.status() != FocusStatus.RUNNING) {
            return view(settle(user, row, time, false), time, false);
        }
        checkVersion(row, input.version());
        row = settle(user, row, time, false);
        if (row.status() == FocusStatus.RUNNING) {
            row = suspend(user, row, time, kind, input.eventKey());
        }
        return view(row, time, false);
    }

    @Transactional
    public FocusView resume(long user, long id, Integer version) {
        FocusRow row = locked(user, id);
        checkVersion(row, version);
        LocalDateTime time = now();
        row = settle(user, row, time, false);
        if (row.status() == FocusStatus.PAUSED) {
            PauseRow pause = db.currentPause(id);
            long paused = row.pauseTotalMs() + millis(pause.startedAt(), time);
            db.closePause(id, pause.seq(), time);
            db.openSegment(id, row.pauseCount() + 1, time);
            row = change(user, row, FocusStatus.RUNNING, null, null, null, row.effectiveTotalMs(),
                    row.pauseCount(), paused, null, null, time);
        }
        return view(row, time, false);
    }

    @Transactional
    public FocusView heartbeat(long user, long id, Integer version) {
        FocusRow row = locked(user, id);
        LocalDateTime time = now();
        if (version == null || row.version() != version) return view(row, time, false);
        row = settle(user, row, time, false);
        if (row.status() == FocusStatus.RUNNING) db.heartbeat(id, row.version(), time);
        return view(row, time, false);
    }

    @Transactional
    public FocusView finish(long user, long id, Integer version) {
        FocusRow row = locked(user, id);
        checkVersion(row, version);
        LocalDateTime time = now();
        row = settle(user, row, time, false);
        if (row.status() == FocusStatus.RUNNING) {
            throw error(409, "FOCUS_NOT_FINISHED", "有效专注尚未到点。");
        }
        return view(row, time, false);
    }

    @Transactional
    public FocusView voidFocus(long user, long id, Integer version) {
        FocusRow row = locked(user, id);
        checkVersion(row, version);
        LocalDateTime time = now();
        row = settle(user, row, time, false);
        if (row.status() == FocusStatus.RUNNING || row.status() == FocusStatus.PAUSED) {
            long effective = row.effectiveTotalMs();
            long pauseTotal = row.pauseTotalMs();
            if (row.status() == FocusStatus.RUNNING) {
                SegmentRow segment = db.runningSegment(id);
                effective += millis(segment.startedAt(), time);
                db.closeSegment(id, segment.seq(), time);
            } else {
                PauseRow pause = db.currentPause(id);
                pauseTotal += millis(pause.startedAt(), time);
                db.closePause(id, pause.seq(), time);
            }
            row = change(user, row, FocusStatus.VOID, null, time, null, effective, row.pauseCount(),
                    pauseTotal, "MANUAL", null, null);
        } else if (row.status() != FocusStatus.VOID) {
            throw error(409, "INVALID_FOCUS_STATE", "到点后必须提交自评。");
        }
        return view(row, time, false);
    }

    @Transactional
    public FocusView rate(long user, long id, RateFocus input, String key) {
        if (input.rating() == null || !input.rating().isIntegralNumber() || !input.rating().canConvertToInt()
                || input.rating().intValue() < 1 || input.rating().intValue() > 5) {
            throw bad("请选择 1–5 的整数自评分。");
        }
        int rating = input.rating().intValue();
        lockUser(user);
        String digest = digest(id + "/" + rating + "/" + input.version());
        FocusView saved = replay(user, "FOCUS_RATING", key, digest);
        if (saved != null) return saved;
        FocusRow row = locked(user, id);
        LocalDateTime time = now();
        if (row.status() == FocusStatus.COMPLETED) {
            if (row.rating() != rating) throw error(409, "RATING_ALREADY_SAVED", "自评已经保存。");
        } else {
            checkVersion(row, input.version());
            if (row.status() != FocusStatus.WAIT_RATING) {
                throw error(409, "INVALID_FOCUS_STATE", "只有到点且待自评的会话可以保存。");
            }
            Map<LocalDate, Long> totals = splitDays(db.segments(id));
            long max = totals.values().stream().mapToLong(Long::longValue).max().orElseThrow();
            List<LocalDate> longest = totals.entrySet().stream().filter(entry -> entry.getValue() == max)
                    .map(Map.Entry::getKey).toList();
            LocalDate badgeDate = longest.size() == 1 ? longest.getFirst() : businessDate(row.timerEndedAt());
            long subject = row.subjectId();
            totals.forEach((day, duration) -> db.insertDay(id, day, user, subject, duration));
            row = change(user, row, FocusStatus.COMPLETED, row.timerEndedAt(), time, rating,
                    row.effectiveTotalMs(), row.pauseCount(), row.pauseTotalMs(), null, badgeDate, null);
            LocalDate today = businessDate(time);
            if (totals.containsKey(today) && db.minutesOn(user, today) >= 180) db.addReminder(user, today, time);
        }
        FocusView result = view(row, time, true);
        remember(user, "FOCUS_RATING", key, digest, result, time);
        return result;
    }

    List<FocusView> records(long user) {
        LocalDateTime time = now();
        return db.records(user).stream().map(row -> view(row, time, false)).toList();
    }

    @Transactional
    public RestView rest(long user, HttpSession browser) {
        lockUser(user);
        LocalDateTime time = now();
        FocusRow active = db.active(user);
        if (active != null && settle(user, active, time, false).status() != FocusStatus.VOID) {
            throw error(409, "ACTIVE_FOCUS", "请先处理当前专注或提交自评。");
        }
        RestView current = (RestView) browser.getAttribute(REST_ATTRIBUTE);
        Instant start = instant(time);
        if (current != null && current.endsAt().isAfter(start)) return current;
        RestView rest = new RestView(start, start.plusSeconds(300));
        browser.setAttribute(REST_ATTRIBUTE, rest);
        return rest;
    }

    List<ReminderView> reminders(long user) {
        return db.reminders(user, businessDate(now())).stream().map(FocusService::reminderView).toList();
    }

    @Transactional
    public ReminderView acknowledge(long user, LocalDate date) {
        db.acknowledge(user, date, now());
        ReminderRow row = db.reminder(user, date);
        if (row == null) throw missing("没有找到这条提醒。");
        return reminderView(row);
    }

    private FocusRow settle(long user, FocusRow row, LocalDateTime time, boolean recover) {
        if (row.status() == FocusStatus.RUNNING) {
            SegmentRow segment = db.runningSegment(row.id());
            LocalDateTime last = row.lastSeenAt() == null ? segment.startedAt() : row.lastSeenAt();
            boolean stale = millis(last, time) >= leaseMs;
            if (recover || stale) {
                row = suspend(user, row, last.isAfter(time) ? time : last,
                        recover ? PauseKind.RECOVERY : PauseKind.HEARTBEAT_TIMEOUT, UUID.randomUUID().toString());
            } else if (millis(segment.startedAt(), time) >= row.plannedDurationMs() - row.effectiveTotalMs()) {
                row = endTimer(user, row, segment);
            }
        }
        if (row.status() == FocusStatus.PAUSED) {
            PauseRow pause = db.currentPause(row.id());
            long total = row.pauseTotalMs() + millis(pause.startedAt(), time);
            if (total > row.plannedDurationMs() / 10) {
                db.closePause(row.id(), pause.seq(), time);
                row = change(user, row, FocusStatus.VOID, null, time, null, row.effectiveTotalMs(),
                        row.pauseCount(), total, "PAUSE_DURATION_LIMIT", null, null);
            }
        }
        return row;
    }

    private FocusRow suspend(long user, FocusRow row, LocalDateTime time, PauseKind kind, String key) {
        SegmentRow segment = db.runningSegment(row.id());
        if (millis(segment.startedAt(), time) >= row.plannedDurationMs() - row.effectiveTotalMs()) {
            return endTimer(user, row, segment);
        }
        LocalDateTime end = time.isBefore(segment.startedAt()) ? segment.startedAt() : time;
        db.closeSegment(row.id(), segment.seq(), end);
        long effective = row.effectiveTotalMs() + millis(segment.startedAt(), end);
        int count = row.pauseCount() + 1;
        db.openPause(row.id(), count, end, kind, key);
        if (count > 3) {
            db.closePause(row.id(), count, end);
            return change(user, row, FocusStatus.VOID, null, end, null, effective, count,
                    row.pauseTotalMs(), "PAUSE_COUNT_LIMIT", null, null);
        }
        return change(user, row, FocusStatus.PAUSED, null, null, null, effective, count,
                row.pauseTotalMs(), null, null, null);
    }

    private FocusRow endTimer(long user, FocusRow row, SegmentRow segment) {
        LocalDateTime end = segment.startedAt().plus(row.plannedDurationMs() - row.effectiveTotalMs(), ChronoUnit.MILLIS);
        db.closeSegment(row.id(), segment.seq(), end);
        return change(user, row, FocusStatus.WAIT_RATING, end, null, null, row.plannedDurationMs(),
                row.pauseCount(), row.pauseTotalMs(), null, null, null);
    }

    private FocusRow change(long user, FocusRow row, FocusStatus status, LocalDateTime timerEnd,
                            LocalDateTime complete, Integer rating, long effective, int count, long pauseMs,
                            String reason, LocalDate badgeDate, LocalDateTime lastSeen) {
        if (db.transition(row.id(), row.version(), status, timerEnd, complete, rating, effective, count,
                pauseMs, reason, badgeDate, lastSeen) != 1) {
            throw error(409, "VERSION_CONFLICT", "会话已更新，请刷新后重试。");
        }
        return db.session(user, row.id());
    }

    private FocusView view(FocusRow row, LocalDateTime time, boolean includeDays) {
        long active = row.effectiveTotalMs();
        long paused = row.pauseTotalMs();
        if (row.status() == FocusStatus.RUNNING) {
            active += millis(db.runningSegment(row.id()).startedAt(), time);
        } else if (row.status() == FocusStatus.PAUSED) {
            paused += millis(db.currentPause(row.id()).startedAt(), time);
        }
        long remaining = Math.max(0, row.plannedDurationMs() - active);
        return new FocusView(row.id(), row.taskId(), row.subjectId(), row.plannedDurationMs(), row.status(),
                instant(row.startedAt()), instant(row.timerEndedAt()), instant(row.completedAt()), row.rating(),
                row.effectiveTotalMs(), remaining, row.pauseCount(), paused, row.voidReason(), row.badgeDate(), row.version(),
                includeDays ? db.dayTotals(row.id()) : List.of());
    }

    static Map<LocalDate, Long> splitDays(List<SegmentRow> segments) {
        Map<LocalDate, Long> totals = new TreeMap<>();
        for (SegmentRow segment : segments) {
            Instant at = instant(segment.startedAt());
            Instant end = instant(segment.endedAt());
            while (at.isBefore(end)) {
                LocalDate day = at.atZone(BUSINESS_ZONE).toLocalDate();
                Instant midnight = day.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant();
                Instant until = end.isBefore(midnight) ? end : midnight;
                totals.merge(day, Duration.between(at, until).toMillis(), Long::sum);
                at = until;
            }
        }
        return totals;
    }

    private void lockUser(long user) {
        if (db.lockStudent(user) == null) throw error(403, "FORBIDDEN", "学生账号不可用。");
    }

    private FocusRow locked(long user, long id) {
        FocusRow row = db.lockSession(user, id);
        if (row == null) throw missing("专注会话不存在。");
        return row;
    }

    private FocusView replay(long user, String operation, String key, String digest) {
        validateKey(key);
        RequestRecord saved = db.savedRequest(user, operation, key);
        if (saved == null) return null;
        if (!saved.requestHash().equals(digest)) {
            throw error(409, "IDEMPOTENCY_CONFLICT", "同一请求键不能用于不同内容。");
        }
        try {
            return json.readValue(saved.responseJson(), FocusView.class);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not decode stored focus response.", failure);
        }
    }

    private void remember(long user, String operation, String key, String digest, FocusView data, LocalDateTime time) {
        try {
            db.rememberRequest(user, operation, key, digest, json.writeValueAsString(data), time);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not store focus response.", failure);
        }
    }

    private static void validateKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._-]{1,64}")) throw bad("请求键格式无效。");
    }

    private static PauseKind pauseKind(String input) {
        if (input == null) throw bad("请选择暂停类型。");
        try {
            return PauseKind.valueOf(input);
        } catch (IllegalArgumentException failure) {
            throw bad("暂停类型无效。");
        }
    }

    private static void checkVersion(FocusRow row, Integer expected) {
        if (expected != null && expected != row.version()) {
            throw error(409, "VERSION_CONFLICT", "会话已更新，请刷新后重试。");
        }
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }

    private static Instant instant(LocalDateTime time) {
        return time == null ? null : time.toInstant(ZoneOffset.UTC);
    }

    private static LocalDate businessDate(LocalDateTime time) {
        return instant(time).atZone(BUSINESS_ZONE).toLocalDate();
    }

    private static long millis(LocalDateTime start, LocalDateTime end) {
        return Math.max(0, Duration.between(start, end).toMillis());
    }

    private static TaskView taskView(TaskRow row) {
        return new TaskView(row.id(), row.subjectId(), row.title(), row.plannedDurationMs(), instant(row.createdAt()));
    }

    private static ReminderView reminderView(ReminderRow row) {
        return new ReminderView(row.businessDate(), instant(row.triggeredAt()), instant(row.popupShownAt()));
    }

    private static ApiException bad(String text) { return error(400, "BAD_REQUEST", text); }
    private static ApiException missing(String text) { return error(404, "NOT_FOUND", text); }
    private static ApiException error(int status, String code, String text) { return new ApiException(status, code, text); }
}
