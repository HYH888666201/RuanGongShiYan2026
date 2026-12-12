package edu.studytime.statistics;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class WeeklyForecastService {
    private final StatisticsMapper mapper;
    private final Clock clock;

    WeeklyForecastService(StatisticsMapper mapper, ObjectProvider<Clock> clocks) {
        this.mapper = mapper;
        this.clock = clocks.getIfAvailable(() -> Clock.systemUTC()).withZone(ZoneId.of("Asia/Shanghai"));
    }

    record WeekMinutes(LocalDate from, LocalDate to, long minutes) {}
    record Forecast(LocalDate asOfDate, List<WeekMinutes> completedWeeks,
                    LocalDate nextWeekFrom, LocalDate nextWeekTo,
                    long estimatedMinutes, long lastWeekMinutes, long deltaMinutes) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Forecast personal(long userId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate monday = StatisticsDates.weekOf(today).from();
        var weeks = new ArrayList<WeekMinutes>(4);
        BigDecimal total = BigDecimal.ZERO;
        for (int offset = 4; offset >= 1; offset--) {
            LocalDate start = monday.minusWeeks(offset);
            long minutes = mapper.student(userId, start, start.plusDays(6)).stream()
                .mapToLong(StatisticsMapper.DailyTotal::minutes).reduce(0L, Math::addExact);
            weeks.add(new WeekMinutes(start, start.plusDays(6), minutes));
            total = total.add(BigDecimal.valueOf(minutes));
        }
        long estimate = total.divide(BigDecimal.valueOf(4), 0, RoundingMode.HALF_UP).longValueExact();
        long last = weeks.get(3).minutes();
        LocalDate next = monday.plusWeeks(1);
        return new Forecast(today, List.copyOf(weeks), next, next.plusDays(6), estimate, last, estimate - last);
    }
}
