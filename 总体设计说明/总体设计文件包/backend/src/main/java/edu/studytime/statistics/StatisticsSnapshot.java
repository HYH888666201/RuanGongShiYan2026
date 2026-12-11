package edu.studytime.statistics;

import edu.studytime.school.TeacherAccessPolicy;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
class StatisticsSnapshot {
    private final StatisticsMapper mapper;
    private final TeacherAccessPolicy access;

    StatisticsSnapshot(StatisticsMapper mapper, TeacherAccessPolicy access) {
        this.mapper = mapper;
        this.access = access;
    }

    record Personal(List<StatisticsMapper.DailyTotal> selected, long currentMinutes, long previousMinutes) {}
    record Classroom(List<StatisticsMapper.DailyTotal> selected,
                     List<StatisticsMapper.DailyTotal> weekly,
                     List<StatisticsMapper.ClassMember> members) {}

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Personal student(long id, StatisticsDates selected, StatisticsDates week, StatisticsDates previous) {
        var current = mapper.student(id, week.from(), week.to());
        var prior = mapper.student(id, previous.from(), previous.to());
        var range = selected.equals(week) ? current
            : selected.equals(previous) ? prior : mapper.student(id, selected.from(), selected.to());
        return new Personal(range, total(current), total(prior));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Classroom classroom(long teacherId, long classId, StatisticsDates selected, StatisticsDates week) {
        access.requireStatistics(teacherId, classId);
        var weekly = mapper.classroom(classId, week.from(), week.to());
        var range = selected.equals(week) ? weekly : mapper.classroom(classId, selected.from(), selected.to());
        return new Classroom(range, weekly, mapper.members(classId));
    }

    private static long total(List<StatisticsMapper.DailyTotal> rows) {
        return rows.stream().mapToLong(StatisticsMapper.DailyTotal::minutes).sum();
    }
}
