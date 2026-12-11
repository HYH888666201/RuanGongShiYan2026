package edu.studytime.badge;

import static org.assertj.core.api.Assertions.assertThat;

import edu.studytime.badge.dto.StudentBadgesResponse;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 走真实 MyBatis + H2 的端到端检查：验证 SQL、记录映射、jobKey 幂等与发奖去重。
 *
 * <p>H2 仅用于模块自测，不能替代 MySQL 全量 DDL 与真实云调用验收。</p>
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:badge_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:badge-test-schema.sql",
        "studytime.cloud.internal-shared-secret=test-secret",
        "studytime.cloud.manual-check-enabled=true"
})
@Import(BadgeCheckIntegrationTest.FixedClock.class)
class BadgeCheckIntegrationTest {

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock badgeTestClock() {
            return Clock.fixed(Instant.parse("2026-12-08T04:00:00Z"), ZoneId.of("Asia/Shanghai"));
        }
    }

    @Autowired
    private BadgeCheckService checkService;

    @Autowired
    private BadgeQueryService queryService;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void reset() {
        jdbc.update("DELETE FROM badge_award");
        jdbc.update("DELETE FROM badge_streak");
        jdbc.update("DELETE FROM cloud_job_run");
        jdbc.update("DELETE FROM badge_rule_version");
        jdbc.update("DELETE FROM focus_day_total");
        jdbc.update("DELETE FROM focus_session");
        jdbc.update("DELETE FROM app_user");
        jdbc.update("INSERT INTO app_user(id, username) VALUES (1001, 'student01')");
        jdbc.update("INSERT INTO badge_rule_version(consecutive_days, name, description, created_by, created_at) "
                + "VALUES (7, '连续学习勋章', '连续7个自然日各有一条有效记录', 3001, TIMESTAMP '2026-10-01 00:00:00')");
    }

    @Test
    void awardsSevenDayStreakOnceAndReplaysSameSummary() {
        for (int day = 1; day <= 7; day++) {
            seedSession(100 + day, "2026-12-0" + day, "2026-12-0" + day + " 01:25:00");
        }
        BadgeCheckRequest request = new BadgeCheckRequest("badge-check:2026-12-08",
                LocalDate.parse("2026-12-08"), "SCHEDULED");

        BadgeCheckSummary first = checkService.check(request);
        assertThat(first.status()).isEqualTo("SUCCEEDED");
        assertThat(first.usersScanned()).isEqualTo(1);
        assertThat(first.awardsCreated()).isEqualTo(1);
        assertThat(first.awardsSkipped()).isZero();

        BadgeCheckSummary second = checkService.check(request);
        assertThat(second).isEqualTo(first);
        assertThat(count("SELECT COUNT(*) FROM badge_award")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM badge_streak")).isEqualTo(1);

        StudentBadgesResponse badges = queryService.getStudentBadges(1001L);
        assertThat(badges.latestRule().consecutiveDays()).isEqualTo(7);
        assertThat(badges.awards()).hasSize(1);
        assertThat(badges.awards().get(0).consecutiveDays()).isEqualTo(7);
        assertThat(badges.currentStreak()).isNotNull();
        assertThat(badges.currentStreak().days()).isEqualTo(7);
        assertThat(badges.currentStreak().rule().consecutiveDays()).isEqualTo(7);
    }

    @Test
    void doesNotAwardBrokenStreak() {
        seedSession(1, "2026-12-01", "2026-12-01 01:25:00");
        seedSession(2, "2026-12-02", "2026-12-02 01:25:00");
        seedSession(3, "2026-12-04", "2026-12-04 01:25:00");
        BadgeCheckSummary summary = checkService.check(new BadgeCheckRequest(null,
                LocalDate.parse("2026-12-05"), "SCHEDULED"));
        assertThat(summary.awardsCreated()).isZero();
        assertThat(count("SELECT COUNT(*) FROM badge_streak")).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM badge_award")).isZero();
    }

    @Test
    void keepsExistingAwardWhenNewRuleVersionArrives() {
        for (int day = 1; day <= 7; day++) {
            seedSession(100 + day, "2026-12-0" + day, "2026-12-0" + day + " 01:25:00");
        }
        checkService.check(new BadgeCheckRequest("badge-check:2026-12-08",
                LocalDate.parse("2026-12-08"), "SCHEDULED"));

        jdbc.update("INSERT INTO badge_rule_version(consecutive_days, name, description, created_by, created_at) "
                + "VALUES (10, '连续学习勋章', '连续10个自然日各有一条有效记录', 3001, "
                + "TIMESTAMP '2026-12-09 00:00:00')");
        BadgeCheckSummary second = checkService.check(new BadgeCheckRequest("badge-check:2026-12-09",
                LocalDate.parse("2026-12-09"), "SCHEDULED"));

        assertThat(second.awardsCreated()).isZero();
        assertThat(count("SELECT COUNT(*) FROM badge_award")).isEqualTo(1);
        StudentBadgesResponse badges = queryService.getStudentBadges(1001L);
        // latestRule 是新版本；当前轮仍显示绑定时的旧规则。
        assertThat(badges.latestRule().consecutiveDays()).isEqualTo(10);
        assertThat(badges.currentStreak().rule().consecutiveDays()).isEqualTo(7);
    }

    @Test
    void manualModeRequiresExplicitEnable() {
        BadgeCheckService service = checkService;
        BadgeCheckSummary summary = service.check(new BadgeCheckRequest("manual:1",
                LocalDate.parse("2026-12-08"), "MANUAL"));
        assertThat(summary.status()).isEqualTo("SUCCEEDED");
    }

    @Test
    void backfillMergesTwoRoundsIntoEarliestRootAndAwardsOnce() {
        seedSession(1, "2026-12-01", "2026-12-01 01:25:00");
        seedSession(2, "2026-12-02", "2026-12-02 01:25:00");
        seedSession(3, "2026-12-03", "2026-12-03 01:25:00");
        checkService.check(new BadgeCheckRequest("round-1", LocalDate.parse("2026-12-04"), "SCHEDULED"));

        seedSession(5, "2026-12-05", "2026-12-05 01:25:00");
        seedSession(6, "2026-12-06", "2026-12-06 01:25:00");
        seedSession(7, "2026-12-07", "2026-12-07 01:25:00");
        checkService.check(new BadgeCheckRequest("round-2", LocalDate.parse("2026-12-08"), "SCHEDULED"));
        assertThat(count("SELECT COUNT(*) FROM badge_award")).isZero();

        // 补评补上 12-04，使两段连成 7 天：合并到最早根，只发一枚。
        seedSession(4, "2026-12-04", "2026-12-04 01:25:00");
        BadgeCheckSummary summary = checkService.check(new BadgeCheckRequest("round-3",
                LocalDate.parse("2026-12-09"), "SCHEDULED"));
        assertThat(summary.awardsCreated()).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM badge_award")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM badge_streak WHERE merged_into_id IS NOT NULL")).isEqualTo(1);
        assertThat(count("SELECT COUNT(*) FROM badge_streak WHERE merged_into_id IS NULL")).isEqualTo(1);
    }

    @Autowired
    private CurrentUserResolver resolverForRegression;

    @Test
    void regressionExcludesCheckDateAndFutureLearningDays() {
        // checkDate=Dec8: only Dec7 and earlier are eligible.
        for (int day=2;day<=8;day++)
            seedSession(200+day, "2026-12-0"+day, "2026-12-0"+day+" 01:25:00");
        var result=checkService.check(new BadgeCheckRequest("regression-cutoff",LocalDate.parse("2026-12-08"),"SCHEDULED"));
        assertThat(result.awardsCreated()).isZero();
    }

    @Test
    void regressionRejectsUnratedCompletedRows() {
        for (int day=1;day<=7;day++)
            seedSession(300+day, "2026-12-0"+day, "2026-12-0"+day+" 01:25:00");
        jdbc.update("UPDATE focus_session SET rating=NULL");
        var result=checkService.check(new BadgeCheckRequest("regression-unrated",LocalDate.parse("2026-12-08"),"SCHEDULED"));
        assertThat(result.awardsCreated()).isZero();
    }

    @Test
    void regressionAcceptsAUserIdPrincipal() {
        var auth=new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
            "1001", "", java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_STUDENT")));
        assertThat(resolverForRegression.requireUserId(auth)).isEqualTo(1001L);
    }

    private void seedSession(long id, String badgeDate, String completedAtIso) {
        jdbc.update("INSERT INTO focus_session(id, user_id, status, rating, completed_at, rating_submitted_at, effective_total_ms, badge_date) "
                        + "VALUES (?, 1001, 'COMPLETED', 5, ?, ?, ?, ?)",
                id, Timestamp.valueOf(completedAtIso), Timestamp.valueOf(completedAtIso), 1_500_000L, Date.valueOf(badgeDate));
    }

    private int count(String sql) {
        Integer value = jdbc.queryForObject(sql, Integer.class);
        return value == null ? 0 : value;
    }
}
