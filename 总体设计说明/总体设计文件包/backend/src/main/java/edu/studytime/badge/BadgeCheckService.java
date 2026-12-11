package edu.studytime.badge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.studytime.badge.BadgeStreakPlanner.DateRange;
import edu.studytime.badge.domain.DayTotal;
import edu.studytime.badge.domain.JobRow;
import edu.studytime.badge.domain.LearningSession;
import edu.studytime.cloud.CloudErrorCodes;
import edu.studytime.cloud.CloudProperties;
import edu.studytime.common.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * 每日勋章检查（F12 / I03）：领取 jobKey → 逐个学生短事务重算 → 保存原摘要。
 *
 * <p>幂等与恢复：SUCCEEDED 直接回原摘要；FAILED 同键可重试；RUNNING 超过 30 分钟按异常恢复。
 * 有任务记录不代表业务成功，必须看 status。</p>
 */
@Service
public class BadgeCheckService {

    private static final Logger log = LoggerFactory.getLogger(BadgeCheckService.class);
    private static final long RUNNING_TIMEOUT_MINUTES = 30L;
    private static final int DIAGNOSTIC_MAX_LENGTH = 200;
    private static final String JOB_TYPE = "BADGE_CHECK";

    private final BadgeMapper mapper;
    private final BadgeStreakUpdater updater;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final CloudProperties cloudProperties;

    public BadgeCheckService(BadgeMapper mapper, BadgeStreakUpdater updater, ObjectMapper objectMapper,
                             org.springframework.beans.factory.ObjectProvider<Clock> clocks, CloudProperties cloudProperties) {
        this.mapper = mapper;
        this.updater = updater;
        this.objectMapper = objectMapper;
        this.clock = clocks.getIfAvailable(() -> Clock.system(BadgeConfig.BUSINESS_ZONE)).withZone(BadgeConfig.BUSINESS_ZONE);
        this.cloudProperties = cloudProperties;
    }

    public BadgeCheckSummary check(BadgeCheckRequest request) {
        if (request == null) {
            throw new ApiException(400, "BAD_REQUEST", "检查请求不能为空");
        }
        String mode = request.normalizedMode();
        if (!BadgeCheckRequest.MODE_SCHEDULED.equals(mode) && !BadgeCheckRequest.MODE_MANUAL.equals(mode)) {
            throw new ApiException(400, "BAD_REQUEST", "mode 只支持 SCHEDULED 或 MANUAL");
        }
        if (BadgeCheckRequest.MODE_MANUAL.equals(mode) && !cloudProperties.isManualCheckEnabled()) {
            throw new ApiException(403, "FORBIDDEN", "手动检查仅测试环境启用");
        }
        LocalDate checkDate = request.checkDate() != null ? request.checkDate() : LocalDate.now(clock);
        String jobKey = request.jobKey() == null || request.jobKey().isBlank()
                ? "badge-check:" + checkDate
                : request.jobKey().trim();
        if (jobKey.length() > 120) {
            throw new ApiException(400, "BAD_REQUEST", "jobKey 过长");
        }

        // 已成功：直接回原摘要，不重复执行业务。
        JobRow existing = mapper.selectJob(jobKey);
        if (existing != null && "SUCCEEDED".equals(existing.status())) {
            return replayFor(readSummary(existing),checkDate);
        }
        Instant startedAt = Instant.now(clock);
        BadgeCheckSummary replay=claimJob(jobKey, existing, startedAt);
        if(replay!=null) return replayFor(replay,checkDate);

        try {
            LocalDate checkedThrough = checkDate.minusDays(1);
            Map<Long, List<LocalDate>> learningDays = loadLearningDays(checkedThrough);
            LocalDate checkedFrom = learningDays.values().stream().flatMap(List::stream)
                    .min(LocalDate::compareTo).orElse(checkedThrough);
            int usersScanned = 0;
            int awardsCreated = 0;
            int awardsSkipped = 0;
            for (Map.Entry<Long, List<LocalDate>> entry : learningDays.entrySet()) {
                usersScanned++;
                List<DateRange> groups = BadgeStreakPlanner.group(entry.getValue());
                BadgeStreakUpdater.UpdateResult result = updater.processUser(entry.getKey(), groups, Instant.now(clock));
                awardsCreated += result.created();
                awardsSkipped += result.skipped();
            }
            BadgeCheckSummary summary = new BadgeCheckSummary(jobKey, "SUCCEEDED", checkedFrom, checkedThrough,
                    usersScanned, awardsCreated, awardsSkipped, startedAt, Instant.now(clock), null);
            mapper.finishJobSucceeded(jobKey, summary.finishedAt(), writeSummary(summary));
            log.info("勋章检查完成 jobKey={} 用户={} 新增={} 跳过={}", jobKey, usersScanned, awardsCreated, awardsSkipped);
            return summary;
        } catch (RuntimeException e) {
            log.error("勋章检查失败 jobKey={}", jobKey, e);
            try {
                mapper.finishJobFailed(jobKey, Instant.now(clock), abbreviate(e.getMessage()));
            } catch (RuntimeException markFailure) {
                log.error("标记任务失败时再次出错 jobKey={}", jobKey, markFailure);
            }
            if (e instanceof ApiException apiException) {
                throw apiException;
            }
            throw new ApiException(500, "INTERNAL_ERROR", "勋章检查失败，可稍后重试");
        }
    }

    private BadgeCheckSummary replayFor(BadgeCheckSummary summary, LocalDate checkDate) {
        if(!summary.checkedThrough().equals(checkDate.minusDays(1)))
            throw new ApiException(409,CloudErrorCodes.IDEMPOTENCY_CONFLICT,"同一jobKey对应不同检查日期");
        return summary;
    }

    private BadgeCheckSummary claimJob(String jobKey, JobRow existing, Instant startedAt) {
        if (existing == null) {
            try { mapper.insertJob(jobKey,JOB_TYPE,startedAt); return null; }
            catch(org.springframework.dao.DuplicateKeyException ex) { existing=mapper.selectJob(jobKey); }
        }
        if(existing!=null && "SUCCEEDED".equals(existing.status())) return readSummary(existing);
        Instant cutoff=startedAt.minus(Duration.ofMinutes(RUNNING_TIMEOUT_MINUTES));
        if(mapper.restartJobIfRecoverable(jobKey,startedAt,cutoff)==1) return null;
        var latest=mapper.selectJob(jobKey);
        if(latest!=null && "SUCCEEDED".equals(latest.status())) return readSummary(latest);
        throw new ApiException(409,CloudErrorCodes.JOB_IN_PROGRESS,"同一检查任务正在执行");
    }

    private Map<Long, List<LocalDate>> loadLearningDays(LocalDate checkedThrough) {
        List<LearningSession> sessions = mapper.selectCompletedSessions();
        List<DayTotal> dayTotals = mapper.selectDayTotals();
        Map<Long, List<DayTotal>> bySession = new HashMap<>();
        for (DayTotal dayTotal : dayTotals) {
            bySession.computeIfAbsent(dayTotal.sessionId(), key -> new ArrayList<>()).add(dayTotal);
        }
        Map<Long, TreeSet<LocalDate>> result = new TreeMap<>();
        for (LearningSession session : sessions) {
            LocalDate date = resolveLearningDate(session, bySession.getOrDefault(session.id(), List.of()));
            if (date != null && !date.isAfter(checkedThrough)) {
                result.computeIfAbsent(session.userId(), key -> new TreeSet<>()).add(date);
            }
        }
        Map<Long, List<LocalDate>> days = new TreeMap<>();
        result.forEach((userId, dates) -> days.put(userId, new ArrayList<>(dates)));
        return days;
    }

    /**
     * 一条专注只认定一个学习日：优先使用 B 已解析的 badge_date；
     * 否则按各自然日原始有效毫秒取多的一天，相等时归计时完成日（北京时间）。
     */
    private LocalDate resolveLearningDate(LearningSession session, List<DayTotal> totals) {
        if (session.badgeDate() != null) {
            return session.badgeDate();
        }
        if (!totals.isEmpty()) {
            long max = totals.stream().mapToLong(DayTotal::effectiveMs).max().orElse(0L);
            List<DayTotal> top = totals.stream().filter(day -> day.effectiveMs() == max).toList();
            if (top.size() == 1) {
                return top.get(0).businessDate();
            }
            LocalDate completedDate = session.completedAt() == null
                    ? null
                    : session.completedAt().atZone(BadgeConfig.BUSINESS_ZONE).toLocalDate();
            if (completedDate != null) {
                for (DayTotal day : top) {
                    if (completedDate.equals(day.businessDate())) {
                        return completedDate;
                    }
                }
            }
            return top.get(0).businessDate();
        }
        return session.completedAt() == null
                ? null
                : session.completedAt().atZone(BadgeConfig.BUSINESS_ZONE).toLocalDate();
    }

    private BadgeCheckSummary readSummary(JobRow jobRow) {
        if (jobRow.summaryJson() == null || jobRow.summaryJson().isBlank()) {
            throw new ApiException(500, "INTERNAL_ERROR", "任务已成功但缺少原摘要，请核对 cloud_job_run");
        }
        try {
            return objectMapper.readValue(jobRow.summaryJson(), BadgeCheckSummary.class);
        } catch (JsonProcessingException e) {
            throw new ApiException(500, "INTERNAL_ERROR", "任务原摘要无法解析，请核对 cloud_job_run");
        }
    }

    private String writeSummary(BadgeCheckSummary summary) {
        try {
            return objectMapper.writeValueAsString(summary);
        } catch (JsonProcessingException e) {
            throw new ApiException(500, "INTERNAL_ERROR", "检查摘要序列化失败");
        }
    }

    private static String abbreviate(String message) {
        if (message == null) {
            return null;
        }
        String singleLine = message.replaceAll("\\s+", " ").trim();
        return singleLine.length() <= DIAGNOSTIC_MAX_LENGTH
                ? singleLine
                : singleLine.substring(0, DIAGNOSTIC_MAX_LENGTH);
    }
}
