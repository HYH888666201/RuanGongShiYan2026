package edu.studytime.statistics;

import edu.studytime.cloud.SubjectRatioClient;
import edu.studytime.cloud.SubjectRatioClient.SubjectMinutes;
import edu.studytime.cloud.SubjectRatioClient.SubjectRatio;
import edu.studytime.cloud.SubjectRatioClient.SubjectRatioRequest;
import edu.studytime.cloud.SubjectRatioClient.SubjectRatioResult;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:statistics;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.sql.init.schema-locations=classpath:test-schema.sql,classpath:statistics-test-schema.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StatisticsIntegrationTest {
    private static final String STUDENT = "/api/v1/student/statistics";
    private static final String TEACHER = "/api/v1/teacher/classes/{id}/statistics";
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate db;
    @MockitoBean private SubjectRatioClient cloud;

    @TestConfiguration
    static class FixedTime {
        @Bean Clock statisticsClock() {
            return Clock.fixed(Instant.parse("2026-11-22T16:05:00Z"), ZoneOffset.UTC);
        }
    }

    @BeforeEach
    void seed() {
        for (String table : List.of("focus_day_total", "focus_session", "teacher_class", "student_class",
                "subject", "class_group", "app_user")) {
            db.update("DELETE FROM " + table);
        }
        db.update("INSERT INTO class_group VALUES (1,'四人班'),(2,'其他班')");
        db.update("INSERT INTO subject VALUES (1,'数学',TRUE,0),(2,'旧科目',FALSE,0)");
        student(1001L, "Bravo", "bravo", 1);
        student(1002L, "Alpha", "alpha", 1);
        student(1003L, "松林", "songlin", 1);
        student(1004L, null, null, 1);
        student(1005L, "Zulu", "zulu", 2);
        db.update("""
            INSERT INTO app_user
            VALUES(2001,'teacher','test','TEACHER','教师姓名',NULL,NULL,TRUE)
            """);
        db.update("INSERT INTO teacher_class VALUES (2001,1)");
    }

    @Test
    void aggregatesBeforeRoundingAndJoinsOnlySubmittedSessions() throws Exception {
        session(1, 1001, 1, "COMPLETED", 4, true);
        day(1, "2026-11-23", 1001, 1, 1_830_000);
        day(1, "2026-11-24", 1001, 1, 120_000);
        session(2, 1001, 1, "COMPLETED", 4, true);
        day(2, "2026-11-23", 1001, 1, 1_848_000);
        session(3, 1001, 2, "COMPLETED", 3, true);
        day(3, "2026-11-22", 1001, 2, 600_000);
        session(4, 1001, 1, "WAIT_RATING", null, false);
        day(4, "2026-11-23", 1001, 1, 600_000);
        session(5, 1001, 1, "VOID", null, false);
        day(5, "2026-11-23", 1001, 1, 600_000);
        session(6, 1001, 1, "COMPLETED", 5, false);
        day(6, "2026-11-23", 1001, 1, 600_000);
        session(7, 1002, 1, "COMPLETED", 5, true);
        day(7, "2026-11-23", 1002, 1, 600_000);
        given(cloud.compute(any())).willReturn(new SubjectRatioResult(71,
            List.of(new SubjectRatio(1, "85.92"), new SubjectRatio(2, "14.08")), "cloud-test-id"));

        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT"))
                .param("from", "2026-11-22").param("to", "2026-11-23"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalMinutes").value(71))
            .andExpect(jsonPath("$.data.subjects[0].minutes").value(61))
            .andExpect(jsonPath("$.data.subjects[1].enabled").value(false))
            .andExpect(jsonPath("$.data.weekComparison.currentWeek.from").value("2026-11-23"))
            .andExpect(jsonPath("$.data.weekComparison.currentWeek.minutes").value(63))
            .andExpect(jsonPath("$.data.weekComparison.previousWeek.minutes").value(10))
            .andExpect(jsonPath("$.data.weekComparison.deltaMinutes").value(53))
            .andExpect(jsonPath("$.data.subjects[1].ratioPercent").value("14.08"))
            .andExpect(jsonPath("$.data.cloudRequestId").value("cloud-test-id"));
        verify(cloud).compute(new SubjectRatioRequest(LocalDate.parse("2026-11-22"),
            LocalDate.parse("2026-11-23"), List.of(new SubjectMinutes(1, 61), new SubjectMinutes(2, 10))));
    }

    @Test
    void checksAuthorizationAndRanksOnlyByAnonymousFields() throws Exception {
        mvc.perform(get(TEACHER, 1).with(user("2001").roles("TEACHER")))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CLASS_TOO_SMALL"))
            .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(get(TEACHER, 2).with(user("2001").roles("TEACHER")))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN_CLASS"));
        mvc.perform(get(TEACHER, 1).with(user("1001").roles("STUDENT")))
            .andExpect(status().isForbidden());
        verifyNoInteractions(cloud);

        db.update("UPDATE student_class SET class_id=1 WHERE student_id=1005");
        for (long id : List.of(1001L, 1002L, 1003L, 1005L)) {
            session(id, id, 1, "COMPLETED", 5, true);
            day(id, "2026-11-23", id, 1, id < 1003 ? 120_000 : 59_999);
        }
        mvc.perform(get(TEACHER, 1).with(user("2001").roles("TEACHER"))
                .param("from", "2026-11-21").param("to", "2026-11-22"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalMinutes").value(0))
            .andExpect(jsonPath("$.data.ranking.length()").value(5))
            .andExpect(jsonPath("$.data.ranking[0].alias").value("Alpha"))
            .andExpect(jsonPath("$.data.ranking[1].alias").value("Bravo"))
            .andExpect(jsonPath("$.data.ranking[1].minutes").value(2))
            .andExpect(jsonPath("$.data.ranking[0].userId").doesNotExist())
            .andExpect(jsonPath("$.data.ranking[0].sortKey").doesNotExist());
        given(cloud.compute(any())).willThrow(new IllegalStateException("not a real cloud call"));
        mvc.perform(get(TEACHER, 1).with(user("2001").roles("TEACHER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalMinutes").value(4))
            .andExpect(jsonPath("$.data.ratioStatus").value("UNAVAILABLE"))
            .andExpect(jsonPath("$.data.ranking[2].minutes").value(0));
    }

    @Test
    void distinguishesNoRowsFromValidSecondsAndRejectsInvalidRanges() throws Exception {
        mvc.perform(get(STUDENT)).andExpect(status().isUnauthorized());
        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT")).param("from", "2026-11-23"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT"))
                .param("from", "2026-11-31").param("to", "2026-12-01"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT"))
                .param("from", "2026-11-24").param("to", "2026-11-23"))
            .andExpect(status().isBadRequest());
        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasRecords").value(false))
            .andExpect(jsonPath("$.data.ratioStatus").value("EMPTY"));
        session(1, 1001, 1, "COMPLETED", 4, true);
        day(1, "2026-11-23", 1001, 1, 30_000);
        mvc.perform(get(STUDENT).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasRecords").value(true))
            .andExpect(jsonPath("$.data.ratioStatus").value("ZERO_TOTAL"))
            .andExpect(jsonPath("$.data.totalMinutes").value(0));
        verifyNoInteractions(cloud);
    }

    private void student(long id, String alias, String sortKey, int classroom) {
        db.update("INSERT INTO app_user VALUES (?,?,'test','STUDENT','学生姓名',?,?,TRUE)",
            id, "student" + id, alias, sortKey);
        db.update("INSERT INTO student_class VALUES (?,?)", id, classroom);
    }

    private void session(long id, long user, long subject, String state, Integer rating, boolean submitted) {
        db.update("""
            INSERT INTO focus_session(id,user_id,subject_id,status,rating,rating_submitted_at)
            VALUES (?,?,?,?,?,?)
            """, id, user, subject, state, rating, submitted ? "2026-11-24 11:00:00" : null);
    }

    private void day(long session, String date, long user, long subject, long millis) {
        db.update("INSERT INTO focus_day_total VALUES (?,?,?,?,?)", session, LocalDate.parse(date),
            user, subject, millis);
    }
}
