package edu.studytime.badge;

import edu.studytime.badge.domain.AwardRow;
import edu.studytime.badge.domain.BadgeRows.AwardInsert;
import edu.studytime.badge.domain.BadgeRows.RuleVersionInsert;
import edu.studytime.badge.domain.BadgeRows.StreakInsert;
import edu.studytime.badge.domain.DayTotal;
import edu.studytime.badge.domain.IdempotencyRow;
import edu.studytime.badge.domain.JobRow;
import edu.studytime.badge.domain.LearningSession;
import edu.studytime.badge.domain.RuleVersion;
import edu.studytime.badge.domain.StreakRow;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** D 模块数据访问。只写勋章/云任务表，只读 B 的有效记录与 app_user。 */
@Mapper
public interface BadgeMapper {

    // ---------------------------------------------------------------- 规则版本

    @Select("SELECT id, consecutive_days AS consecutiveDays, name, description, "
            + "created_by AS createdBy, created_at AS createdAt "
            + "FROM badge_rule_version ORDER BY id DESC")
    List<RuleVersion> selectRuleVersions();

    @Select("SELECT id, consecutive_days AS consecutiveDays, name, description, "
            + "created_by AS createdBy, created_at AS createdAt "
            + "FROM badge_rule_version ORDER BY id DESC LIMIT 1")
    RuleVersion selectLatestRule();

    @Select("SELECT id, consecutive_days AS consecutiveDays, name, description, "
            + "created_by AS createdBy, created_at AS createdAt "
            + "FROM badge_rule_version WHERE id = #{id}")
    RuleVersion selectRuleById(@Param("id") long id);

    @Insert("INSERT INTO badge_rule_version(consecutive_days, name, description, created_by, created_at) "
            + "VALUES(#{consecutiveDays}, #{name}, #{description}, #{createdBy}, #{createdAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertRule(RuleVersionInsert insert);

    // ---------------------------------------------------------------- B 的有效记录（只读）

    @Select("SELECT id, user_id AS userId, completed_at AS completedAt, "
            + "effective_total_ms AS effectiveTotalMs, badge_date AS badgeDate "
            + "FROM focus_session WHERE status = 'COMPLETED' AND rating BETWEEN 1 AND 5 AND rating_submitted_at IS NOT NULL")
    List<LearningSession> selectCompletedSessions();

    @Select("SELECT session_id AS sessionId, business_date AS businessDate, effective_ms AS effectiveMs "
            + "FROM focus_day_total")
    List<DayTotal> selectDayTotals();

    @Select("SELECT id FROM app_user WHERE id=#{userId} FOR UPDATE")
    Long lockStudent(@Param("userId") long userId);

    @Select("SELECT MIN(COALESCE(timer_ended_at,completed_at)) FROM focus_session "
        + "WHERE user_id=#{userId} AND badge_date=#{date} AND status='COMPLETED' "
        + "AND rating BETWEEN 1 AND 5 AND rating_submitted_at IS NOT NULL")
    Instant firstLearningMoment(@Param("userId") long userId,@Param("date") LocalDate date);

    // ---------------------------------------------------------------- 连续轮次

    @Select("SELECT id, user_id AS userId, first_date AS firstDate, last_date AS lastDate, "
            + "rule_version_id AS ruleVersionId, merged_into_id AS mergedIntoId "
            + "FROM badge_streak WHERE user_id = #{userId} AND merged_into_id IS NULL")
    List<StreakRow> selectRootStreaks(@Param("userId") long userId);

    @Insert("INSERT INTO badge_streak(user_id, first_date, last_date, rule_version_id, merged_into_id) "
            + "VALUES(#{userId}, #{firstDate}, #{lastDate}, #{ruleVersionId}, #{mergedIntoId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertStreak(StreakInsert insert);

    @Update("UPDATE badge_streak SET first_date = #{firstDate}, last_date = #{lastDate} WHERE id = #{id}")
    int updateStreakRange(@Param("id") long id, @Param("firstDate") LocalDate firstDate,
                          @Param("lastDate") LocalDate lastDate);

    @Update("UPDATE badge_streak SET merged_into_id = #{rootId} WHERE id = #{id}")
    int mergeStreak(@Param("id") long id, @Param("rootId") long rootId);

    // ---------------------------------------------------------------- 奖章

    @Select("SELECT id, streak_id AS streakId, user_id AS userId, rule_version_id AS ruleVersionId, "
            + "name_snapshot AS nameSnapshot, description_snapshot AS descriptionSnapshot, "
            + "days_snapshot AS daysSnapshot, awarded_at AS awardedAt "
            + "FROM badge_award WHERE user_id = #{userId} ORDER BY id")
    List<AwardRow> selectAwardsByUser(@Param("userId") long userId);

    @Insert("INSERT INTO badge_award(streak_id, user_id, rule_version_id, name_snapshot, "
            + "description_snapshot, days_snapshot, awarded_at) "
            + "VALUES(#{streakId}, #{userId}, #{ruleVersionId}, #{nameSnapshot}, "
            + "#{descriptionSnapshot}, #{daysSnapshot}, #{awardedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertAward(AwardInsert insert);

    @Update("UPDATE badge_award SET streak_id = #{rootId} WHERE id = #{awardId}")
    int repointAward(@Param("awardId") long awardId, @Param("rootId") long rootId);

    // ---------------------------------------------------------------- 账号（只读）

    @Select("SELECT id FROM app_user WHERE username = #{username}")
    Long selectUserIdByUsername(@Param("username") String username);

    // ---------------------------------------------------------------- 云任务

    @Select("SELECT job_key AS jobKey, job_type AS jobType, status, started_at AS startedAt, "
            + "finished_at AS finishedAt, diagnostic, summary_json AS summaryJson "
            + "FROM cloud_job_run WHERE job_key = #{jobKey}")
    JobRow selectJob(@Param("jobKey") String jobKey);

    @Insert("INSERT INTO cloud_job_run(job_key, job_type, status, started_at) "
            + "VALUES(#{jobKey}, #{jobType}, 'RUNNING', #{startedAt})")
    int insertJob(@Param("jobKey") String jobKey, @Param("jobType") String jobType,
                  @Param("startedAt") Instant startedAt);

    @Update("UPDATE cloud_job_run SET status='RUNNING',started_at=#{startedAt},finished_at=NULL,diagnostic=NULL,summary_json=NULL "
        + "WHERE job_key=#{jobKey} AND (status='FAILED' OR (status='RUNNING' AND (started_at IS NULL OR started_at<=#{cutoff})))")
    int restartJobIfRecoverable(@Param("jobKey") String jobKey,@Param("startedAt") Instant startedAt,@Param("cutoff") Instant cutoff);

    @Update("UPDATE cloud_job_run SET status = 'SUCCEEDED', finished_at = #{finishedAt}, "
            + "summary_json = #{summaryJson} WHERE job_key = #{jobKey}")
    int finishJobSucceeded(@Param("jobKey") String jobKey, @Param("finishedAt") Instant finishedAt,
                           @Param("summaryJson") String summaryJson);

    @Update("UPDATE cloud_job_run SET status = 'FAILED', finished_at = #{finishedAt}, "
            + "diagnostic = #{diagnostic} WHERE job_key = #{jobKey}")
    int finishJobFailed(@Param("jobKey") String jobKey, @Param("finishedAt") Instant finishedAt,
                        @Param("diagnostic") String diagnostic);

    // ---------------------------------------------------------------- 请求幂等

    @Select("SELECT request_hash AS requestHash, response_json AS responseJson "
            + "FROM idempotency_record WHERE user_id = #{userId} AND operation = #{operation} "
            + "AND request_key = #{requestKey}")
    IdempotencyRow selectIdempotency(@Param("userId") long userId, @Param("operation") String operation,
                                     @Param("requestKey") String requestKey);

    @Insert("INSERT INTO idempotency_record(user_id, operation, request_key, request_hash, "
            + "response_json, created_at) VALUES(#{userId}, #{operation}, #{requestKey}, "
            + "#{requestHash}, #{responseJson}, #{createdAt})")
    int insertIdempotency(@Param("userId") long userId, @Param("operation") String operation,
                          @Param("requestKey") String requestKey, @Param("requestHash") String requestHash,
                          @Param("responseJson") String responseJson, @Param("createdAt") Instant createdAt);
}
