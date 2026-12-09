package edu.studytime.focus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
interface FocusMapper {
    String FIELDS = """
            SELECT id, task_id, subject_id, planned_duration_ms, status, started_at, timer_ended_at,
                   completed_at, rating, effective_total_ms, pause_count, pause_total_ms,
                   void_reason, badge_date, version, last_seen_at
            FROM focus_session
            """;

    @Select("SELECT id FROM app_user WHERE id = #{user} AND enabled AND role = 'STUDENT' FOR UPDATE")
    Long lockStudent(@Param("user") long user);

    @Select("SELECT started_at, ends_at FROM rest_state WHERE user_id = #{user} AND ends_at > #{now}")
    RestRow activeRest(@Param("user") long user, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO rest_state (user_id, started_at, ends_at) VALUES (#{user}, #{startedAt}, #{endsAt})
            ON DUPLICATE KEY UPDATE started_at = #{startedAt}, ends_at = #{endsAt}
            """)
    void saveRest(@Param("user") long user, @Param("startedAt") LocalDateTime startedAt,
                  @Param("endsAt") LocalDateTime endsAt);

    @Select("SELECT COUNT(*) FROM subject WHERE id = #{id} AND enabled")
    int enabledSubject(@Param("id") long id);

    @Insert("""
            INSERT INTO study_task (user_id, subject_id, title, planned_duration_ms, created_at)
            VALUES (#{user}, #{subject}, #{title}, #{duration}, #{now})
            """)
    void insertTask(@Param("user") long user, @Param("subject") long subject, @Param("title") String title,
                    @Param("duration") long duration, @Param("now") LocalDateTime now);

    @Select("SELECT LAST_INSERT_ID()")
    long insertedId();

    @Select("""
            SELECT id, subject_id, title, planned_duration_ms, created_at
            FROM study_task WHERE user_id = #{user} AND id = #{id}
            """)
    TaskRow task(@Param("user") long user, @Param("id") long id);

    @Select("""
            SELECT id, subject_id, title, planned_duration_ms, created_at
            FROM study_task WHERE user_id = #{user} ORDER BY created_at DESC, id DESC
            """)
    List<TaskRow> tasks(@Param("user") long user);

    @Select(FIELDS + "WHERE active_user_id = #{user} FOR UPDATE")
    FocusRow active(@Param("user") long user);

    @Select(FIELDS + "WHERE user_id = #{user} AND id = #{id} FOR UPDATE")
    FocusRow lockSession(@Param("user") long user, @Param("id") long id);

    @Select(FIELDS + "WHERE user_id = #{user} AND id = #{id}")
    FocusRow session(@Param("user") long user, @Param("id") long id);

    @Select(FIELDS + """
            WHERE user_id = #{user} AND status IN ('COMPLETED','VOID')
            ORDER BY started_at DESC, id DESC
            """)
    List<FocusRow> records(@Param("user") long user);

    @Insert("""
            INSERT INTO focus_session (user_id, task_id, subject_id, planned_duration_ms, status, started_at, last_seen_at)
            VALUES (#{user}, #{task.id}, #{task.subjectId}, #{task.plannedDurationMs}, 'RUNNING', #{now}, #{now})
            """)
    void insertSession(@Param("user") long user, @Param("task") TaskRow task, @Param("now") LocalDateTime now);

    @Update("""
            UPDATE focus_session SET status = #{status}, timer_ended_at = #{timerEnded},
              completed_at = #{completed}, rating = #{rating}, rating_submitted_at = IF(#{rating} IS NULL, NULL, #{completed}),
              effective_total_ms = #{effective}, pause_count = #{pauses}, pause_total_ms = #{pauseMs},
              void_reason = #{reason}, badge_date = #{badgeDate}, last_seen_at = #{lastSeen}, version = version + 1
            WHERE id = #{id} AND version = #{version}
            """)
    int transition(@Param("id") long id, @Param("version") int version, @Param("status") FocusStatus status,
                   @Param("timerEnded") LocalDateTime timerEnded, @Param("completed") LocalDateTime completed,
                   @Param("rating") Integer rating, @Param("effective") long effective, @Param("pauses") int pauses,
                   @Param("pauseMs") long pauseMs, @Param("reason") String reason, @Param("badgeDate") LocalDate badgeDate,
                   @Param("lastSeen") LocalDateTime lastSeen);

    @Update("UPDATE focus_session SET last_seen_at = #{now} WHERE id = #{id} AND version = #{version}")
    int heartbeat(@Param("id") long id, @Param("version") int version, @Param("now") LocalDateTime now);

    @Insert("INSERT INTO focus_segment (session_id, seq, started_at) VALUES (#{id}, #{seq}, #{now})")
    void openSegment(@Param("id") long id, @Param("seq") int seq, @Param("now") LocalDateTime now);

    @Select("SELECT seq, started_at, ended_at FROM focus_segment WHERE session_id = #{id} AND ended_at IS NULL")
    SegmentRow runningSegment(@Param("id") long id);

    @Select("SELECT seq, started_at, ended_at FROM focus_segment WHERE session_id = #{id} ORDER BY seq")
    List<SegmentRow> segments(@Param("id") long id);

    @Update("UPDATE focus_segment SET ended_at = #{now} WHERE session_id = #{id} AND seq = #{seq} AND ended_at IS NULL")
    void closeSegment(@Param("id") long id, @Param("seq") int seq, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO pause_event (session_id, seq, started_at, trigger_kind, event_key)
            VALUES (#{id}, #{seq}, #{time}, #{kind}, #{key})
            """)
    void openPause(@Param("id") long id, @Param("seq") int seq, @Param("time") LocalDateTime time,
                   @Param("kind") PauseKind kind, @Param("key") String key);

    @Select("SELECT seq, started_at FROM pause_event WHERE session_id = #{id} AND ended_at IS NULL")
    PauseRow currentPause(@Param("id") long id);

    @Select("SELECT COUNT(*) FROM pause_event WHERE session_id = #{id} AND event_key = #{key}")
    int seenPause(@Param("id") long id, @Param("key") String key);

    @Update("UPDATE pause_event SET ended_at = #{now} WHERE session_id = #{id} AND seq = #{seq} AND ended_at IS NULL")
    void closePause(@Param("id") long id, @Param("seq") int seq, @Param("now") LocalDateTime now);

    @Insert("""
            INSERT INTO focus_day_total (session_id, business_date, user_id, subject_id, effective_ms)
            VALUES (#{id}, #{day}, #{user}, #{subject}, #{duration})
            """)
    void insertDay(@Param("id") long id, @Param("day") LocalDate day, @Param("user") long user,
                   @Param("subject") long subject, @Param("duration") long duration);

    @Select("SELECT business_date, effective_ms FROM focus_day_total WHERE session_id = #{id} ORDER BY business_date")
    List<DayTotal> dayTotals(@Param("id") long id);

    @Select("""
            SELECT CAST(COALESCE(SUM(minutes), 0) AS SIGNED) FROM (
              SELECT FLOOR(SUM(d.effective_ms) / 60000) AS minutes
              FROM focus_day_total d JOIN focus_session s ON s.id = d.session_id
              WHERE d.user_id = #{user} AND d.business_date = #{day}
                AND s.status = 'COMPLETED' AND s.rating IS NOT NULL
              GROUP BY d.subject_id
            ) day_subjects
            """)
    long minutesOn(@Param("user") long user, @Param("day") LocalDate day);

    @Insert("""
            INSERT INTO rest_reminder (user_id, business_date, triggered_at) VALUES (#{user}, #{day}, #{now})
            ON DUPLICATE KEY UPDATE triggered_at = triggered_at
            """)
    void addReminder(@Param("user") long user, @Param("day") LocalDate day, @Param("now") LocalDateTime now);

    @Select("""
            SELECT business_date, triggered_at, popup_shown_at FROM rest_reminder
            WHERE user_id = #{user} AND (business_date = #{today} OR popup_shown_at IS NULL)
            ORDER BY business_date
            """)
    List<ReminderRow> reminders(@Param("user") long user, @Param("today") LocalDate today);

    @Select("""
            SELECT business_date, triggered_at, popup_shown_at FROM rest_reminder
            WHERE user_id = #{user} AND business_date = #{day}
            """)
    ReminderRow reminder(@Param("user") long user, @Param("day") LocalDate day);

    @Update("""
            UPDATE rest_reminder SET popup_shown_at = #{now}
            WHERE user_id = #{user} AND business_date = #{day} AND popup_shown_at IS NULL
            """)
    int acknowledge(@Param("user") long user, @Param("day") LocalDate day, @Param("now") LocalDateTime now);

    @Select("""
            SELECT request_hash, response_json FROM idempotency_record
            WHERE user_id = #{user} AND operation = #{operation} AND request_key = #{key}
            """)
    RequestRecord savedRequest(@Param("user") long user, @Param("operation") String operation, @Param("key") String key);

    @Insert("""
            INSERT INTO idempotency_record (user_id, operation, request_key, request_hash, response_json, created_at)
            VALUES (#{user}, #{operation}, #{key}, #{hash}, #{json}, #{now})
            """)
    void rememberRequest(@Param("user") long user, @Param("operation") String operation, @Param("key") String key,
                         @Param("hash") String hash, @Param("json") String json, @Param("now") LocalDateTime now);
}
