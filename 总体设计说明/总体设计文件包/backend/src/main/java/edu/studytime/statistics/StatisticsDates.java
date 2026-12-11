package edu.studytime.statistics;

import edu.studytime.common.ApiException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;

record StatisticsDates(LocalDate from, LocalDate to) {
    static StatisticsDates requested(String from, String to, StatisticsDates defaultWeek) {
        if (from == null && to == null) {
            return defaultWeek;
        }
        if (!dateFormat(from) || !dateFormat(to)) {
            throw invalidDates();
        }
        try {
            LocalDate start = LocalDate.parse(from);
            LocalDate end = LocalDate.parse(to);
            if (start.getYear() == 0 || end.isBefore(start)) {
                throw invalidDates();
            }
            return new StatisticsDates(start, end);
        } catch (DateTimeParseException ex) {
            throw invalidDates();
        }
    }

    static StatisticsDates weekOf(LocalDate date) {
        LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return new StatisticsDates(monday, monday.plusDays(6));
    }

    private static boolean dateFormat(String date) {
        return date != null && date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    }

    private static ApiException invalidDates() {
        return new ApiException(400, "BAD_REQUEST", "请输入有效的起止日期，且开始日期不能晚于结束日期");
    }
}
