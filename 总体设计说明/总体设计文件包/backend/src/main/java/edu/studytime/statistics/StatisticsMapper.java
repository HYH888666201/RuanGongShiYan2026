package edu.studytime.statistics;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
interface StatisticsMapper {
    String DAILY = """
        SELECT d.user_id, d.subject_id, sub.name AS subject_name, sub.enabled,
               SUM(d.effective_ms) AS effective_ms
        FROM focus_day_total d
        JOIN focus_session s ON s.id = d.session_id
            AND s.user_id = d.user_id AND s.subject_id = d.subject_id
        JOIN subject sub ON sub.id = d.subject_id
        """;
    String DATES = """
          AND d.business_date BETWEEN #{from} AND #{to}
          AND s.status = 'COMPLETED' AND s.rating BETWEEN 1 AND 5
          AND s.rating_submitted_at IS NOT NULL
        GROUP BY d.user_id, d.subject_id, d.business_date, sub.name, sub.enabled
        """;

    record DailyTotal(long userId, long subjectId, String subjectName, boolean enabled, long effectiveMs) {
        long minutes() {
            return effectiveMs / 60_000;
        }
    }
    record ClassMember(long userId, String alias, String sortKey) {}

    @Select(DAILY + "WHERE d.user_id = #{id}\n" + DATES)
    List<DailyTotal> student(@Param("id") long id, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Select(DAILY + """
        JOIN student_class sc ON sc.student_id = d.user_id
        JOIN app_user u ON u.id = sc.student_id AND u.role = 'STUDENT'
        WHERE sc.class_id = #{id}
        """ + DATES)
    List<DailyTotal> classroom(@Param("id") long id, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Select("""
        SELECT u.id AS user_id, u.alias, u.alias_sort_key AS sort_key
        FROM student_class sc
        JOIN app_user u ON u.id = sc.student_id AND u.role = 'STUDENT'
        WHERE sc.class_id = #{id}
        """)
    List<ClassMember> members(long id);
}
