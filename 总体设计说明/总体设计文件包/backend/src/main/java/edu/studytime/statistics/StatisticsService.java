package edu.studytime.statistics;

import edu.studytime.cloud.SubjectRatioClient;
import edu.studytime.cloud.SubjectRatioClient.SubjectMinutes;
import edu.studytime.cloud.SubjectRatioClient.SubjectRatioRequest;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

@Service
class StatisticsService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Shanghai");
    private static final Logger LOG = LoggerFactory.getLogger(StatisticsService.class);
    private final StatisticsSnapshot snapshots;
    private final ObjectProvider<SubjectRatioClient> ratioClients;
    private final Clock clock;

    StatisticsService(StatisticsSnapshot snapshots, ObjectProvider<SubjectRatioClient> ratioClients,
                      ObjectProvider<Clock> clocks) {
        this.snapshots = snapshots;
        this.ratioClients = ratioClients;
        this.clock = clocks.getIfAvailable(() -> Clock.system(BUSINESS_ZONE)).withZone(BUSINESS_ZONE);
    }

    record Subject(long subjectId, String subjectName, boolean enabled, long minutes, String ratioPercent) {}
    record Week(LocalDate from, LocalDate to) {}
    record WeekMinutes(LocalDate from, LocalDate to, long minutes) {}
    record Comparison(WeekMinutes currentWeek, WeekMinutes previousWeek, long deltaMinutes) {}
    record RankingRow(String alias, long minutes) {}
    record RatioError(String code, String message) {}
    record PersonalStatistics(LocalDate from, LocalDate to, boolean hasRecords, long totalMinutes,
                              List<Subject> subjects, String ratioStatus, String cloudRequestId,
                              RatioError ratioError, Comparison weekComparison) {}
    record ClassStatistics(long classId, LocalDate from, LocalDate to, boolean hasRecords, long totalMinutes,
                           List<Subject> subjects, String ratioStatus, String cloudRequestId,
                           RatioError ratioError, Week rankingWeek, List<RankingRow> ranking) {}

    PersonalStatistics personal(long userId, String from, String to) {
        var week = currentWeek();
        var previous = StatisticsDates.weekOf(week.from().minusWeeks(1));
        var selected = StatisticsDates.requested(from, to, week);
        var data = snapshots.student(userId, selected, week, previous);
        var totals = summarize(selected, data.selected());
        var comparison = new Comparison(new WeekMinutes(week.from(), week.to(), data.currentMinutes()),
            new WeekMinutes(previous.from(), previous.to(), data.previousMinutes()),
            data.currentMinutes() - data.previousMinutes());
        return new PersonalStatistics(selected.from(), selected.to(), totals.hasRecords(), totals.minutes(),
            totals.subjects(), totals.ratio().status(), totals.ratio().requestId(), totals.ratio().error(), comparison);
    }

    ClassStatistics classroom(long teacherId, long classId, String from, String to) {
        var week = currentWeek();
        var selected = StatisticsDates.requested(from, to, week);
        var data = snapshots.classroom(teacherId, classId, selected, week);
        var totals = summarize(selected, data.selected());
        Map<Long, Long> byStudent = data.weekly().stream().collect(Collectors.groupingBy(
            StatisticsMapper.DailyTotal::userId, Collectors.summingLong(StatisticsMapper.DailyTotal::minutes)));
        var ranking = data.members().stream()
            .sorted(Comparator.<StatisticsMapper.ClassMember>comparingLong(m -> byStudent.getOrDefault(m.userId(), 0L))
                .reversed().thenComparing(StatisticsService::sortKey).thenComparingLong(StatisticsMapper.ClassMember::userId))
            .map(m -> new RankingRow(visibleAlias(m), byStudent.getOrDefault(m.userId(), 0L)))
            .toList();
        return new ClassStatistics(classId, selected.from(), selected.to(), totals.hasRecords(), totals.minutes(),
            totals.subjects(), totals.ratio().status(), totals.ratio().requestId(), totals.ratio().error(),
            new Week(week.from(), week.to()), ranking);
    }

    private StatisticsDates currentWeek() {
        return StatisticsDates.weekOf(LocalDate.now(clock));
    }

    private Totals summarize(StatisticsDates selected, List<StatisticsMapper.DailyTotal> rows) {
        Map<Long, Subject> subjects = new TreeMap<>();
        for (var row : rows) {
            var item = new Subject(row.subjectId(), row.subjectName(), row.enabled(), row.minutes(), null);
            subjects.merge(row.subjectId(), item, (a, b) ->
                new Subject(a.subjectId(), a.subjectName(), a.enabled(), a.minutes() + b.minutes(), null));
        }
        long minutes = subjects.values().stream().mapToLong(Subject::minutes).sum();
        var ratio = ratios(selected, List.copyOf(subjects.values()), minutes);
        var result = subjects.values().stream().map(s -> new Subject(s.subjectId(), s.subjectName(),
            s.enabled(), s.minutes(), ratio.percentages().get(s.subjectId()))).toList();
        return new Totals(!rows.isEmpty(), minutes, result, ratio);
    }

    private Ratio ratios(StatisticsDates dates, List<Subject> subjects, long minutes) {
        if (subjects.isEmpty()) {
            return new Ratio("EMPTY", null, null, Map.of());
        }
        if (minutes == 0) {
            return new Ratio("ZERO_TOTAL", null, null, Map.of());
        }
        var client = ratioClients.getIfAvailable();
        if (client == null) {
            return unavailable("RATIO_NOT_CONFIGURED", "云端占比尚未连接");
        }
        try {
            var input = subjects.stream().map(s -> new SubjectMinutes(s.subjectId(), s.minutes())).toList();
            var result = client.compute(new SubjectRatioRequest(dates.from(), dates.to(), input));
            if (result == null || result.totalMinutes() != minutes || result.subjects() == null
                    || result.requestId() == null || result.requestId().isBlank()) {
                return unavailable("RATIO_INVALID_RESULT", "云端占比返回异常，请重试");
            }
            Map<Long, String> ratios = new HashMap<>();
            for (var row : result.subjects()) {
                if (row == null || row.ratioPercent() == null
                        || !row.ratioPercent().matches("(?:[0-9]{1,2}\\.[0-9]{2}|100\\.00)")
                        || ratios.putIfAbsent(row.subjectId(), row.ratioPercent()) != null) {
                    return unavailable("RATIO_INVALID_RESULT", "云端占比返回异常，请重试");
                }
            }
            if (ratios.size() != subjects.size() || subjects.stream().anyMatch(s -> !ratios.containsKey(s.subjectId()))) {
                return unavailable("RATIO_INVALID_RESULT", "云端占比返回异常，请重试");
            }
            return new Ratio("OK", result.requestId(), null, ratios);
        } catch (RuntimeException ex) {
            if (ex instanceof edu.studytime.common.ApiException apiError) {
                LOG.warn("Subject ratio failed: code={}, reason={}", apiError.code, apiError.getMessage());
            } else {
                LOG.warn("Subject ratio service failed ({})", ex.getClass().getSimpleName());
            }
            return unavailable("RATIO_UNAVAILABLE", "云端占比暂不可用，请重试");
        }
    }

    private static Ratio unavailable(String code, String message) {
        return new Ratio("UNAVAILABLE", null, new RatioError(code, message), Map.of());
    }

    private static String sortKey(StatisticsMapper.ClassMember member) {
        return member.sortKey() == null || member.sortKey().isBlank()
            ? visibleAlias(member).toLowerCase(Locale.ROOT) : member.sortKey();
    }

    private static String visibleAlias(StatisticsMapper.ClassMember member) {
        return member.alias() == null || member.alias().isBlank() ? "匿名学生" : member.alias();
    }

    private record Totals(boolean hasRecords, long minutes, List<Subject> subjects, Ratio ratio) {}
    private record Ratio(String status, String requestId, RatioError error, Map<Long, String> percentages) {}
}
