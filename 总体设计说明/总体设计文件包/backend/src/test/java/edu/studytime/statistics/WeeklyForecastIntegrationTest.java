package edu.studytime.statistics;

import edu.studytime.cloud.SubjectRatioClient;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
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
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:weekly_forecast;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.sql.init.schema-locations=classpath:test-schema.sql,classpath:statistics-test-schema.sql"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WeeklyForecastIntegrationTest {
    static final String URL = "/api/v1/student/weekly-forecast";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired Clock clock;
    @MockitoBean SubjectRatioClient cloud;
    long sequence;

    static class MovingClock extends Clock {
        final AtomicReference<Instant> time;
        final ZoneId zone;
        MovingClock(AtomicReference<Instant> time, ZoneId zone) { this.time = time; this.zone = zone; }
        public ZoneId getZone() { return zone; }
        public Clock withZone(ZoneId zone) { return new MovingClock(time, zone); }
        public Instant instant() { return time.get(); }
    }
    @TestConfiguration static class Time {
        @Bean Clock forecastClock() {
            return new MovingClock(new AtomicReference<>(Instant.parse("2026-11-22T16:05:00Z")), ZoneOffset.UTC);
        }
    }

    @BeforeEach void seed() {
        ((MovingClock) clock).time.set(Instant.parse("2026-11-22T16:05:00Z"));
        sequence = 0;
        for (String table : List.of("focus_day_total", "focus_session", "teacher_class", "student_class", "subject", "class_group", "app_user")) {
            db.update("DELETE FROM " + table);
        }
        db.update("INSERT INTO class_group VALUES (1,'四人班')");
        db.update("INSERT INTO subject VALUES (1,'数学',TRUE,0),(2,'旧科目',FALSE,0)");
        for (long id = 1001; id <= 1004; id++) {
            db.update("INSERT INTO app_user VALUES (?,?,'test','STUDENT','姓名',?,?,TRUE)", id, "student"+id, "alias"+id, "alias"+id);
            db.update("INSERT INTO student_class VALUES (?,1)", id);
        }
        db.update("INSERT INTO app_user VALUES (2001,'teacher','test','TEACHER','教师',NULL,NULL,TRUE)");
        db.update("INSERT INTO teacher_class VALUES (2001,1)");
    }
    void row(long owner, int subject, String date, long ms, String status, Integer rating, boolean submitted) {
        long id = ++sequence;
        db.update("INSERT INTO focus_session(id,user_id,subject_id,status,rating,rating_submitted_at) VALUES (?,?,?,?,?,?)",
            id, owner, subject, status, rating, submitted ? "2026-11-22 11:00:00" : null);
        db.update("INSERT INTO focus_day_total VALUES (?,?,?,?,?)", id, java.time.LocalDate.parse(date), owner, subject, ms);
    }
    void minutes(long owner, String date, long minutes) { row(owner,1,date,minutes*60000,"COMPLETED",4,true); }
    void four(long... minutes) {
        String[] days = {"2026-10-26", "2026-11-02", "2026-11-09", "2026-11-16"};
        for (int i=0;i<4;i++) if (minutes[i]>0) minutes(1001,days[i],minutes[i]);
    }

    @Test void exactExampleExcludesCurrentFutureAndOlderWeeksAndOtherStudents() throws Exception {
        four(100,120,80,100);
        minutes(1001,"2026-11-23",9999);
        minutes(1001,"2026-11-30",8888);
        minutes(1001,"2026-10-25",7777);
        minutes(1002,"2026-11-16",12345);
        String json = mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.asOfDate").value("2026-11-23"))
            .andExpect(jsonPath("$.data.completedWeeks.length()").value(4))
            .andExpect(jsonPath("$.data.completedWeeks[0].from").value("2026-10-26"))
            .andExpect(jsonPath("$.data.completedWeeks[0].minutes").value(100))
            .andExpect(jsonPath("$.data.completedWeeks[1].minutes").value(120))
            .andExpect(jsonPath("$.data.completedWeeks[2].minutes").value(80))
            .andExpect(jsonPath("$.data.completedWeeks[3].minutes").value(100))
            .andExpect(jsonPath("$.data.completedWeeks[3].to").value("2026-11-22"))
            .andExpect(jsonPath("$.data.nextWeekFrom").value("2026-11-30"))
            .andExpect(jsonPath("$.data.nextWeekTo").value("2026-12-06"))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(100))
            .andExpect(jsonPath("$.data.lastWeekMinutes").value(100))
            .andExpect(jsonPath("$.data.deltaMinutes").value(0))
            .andReturn().getResponse().getContentAsString();
        assertThat(json).doesNotContain("12345", "9999", "8888", "7777", "student1002", "alias1002");
        verifyNoInteractions(cloud);
    }

    @Test void personalReportWorksInFourPersonClassAndIgnoresForgedTargetParameters() throws Exception {
        four(100,120,80,100);
        minutes(1002,"2026-11-16",54321);
        mvc.perform(get("/api/v1/teacher/classes/1/statistics").with(user("2001").roles("TEACHER")))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CLASS_TOO_SMALL"));
        mvc.perform(get(URL).param("userId","1002").param("classId","1").param("from","2026-11-23")
                .with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estimatedMinutes").value(100));
        mvc.perform(get(URL).with(user("1002").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.lastWeekMinutes").value(54321));
    }

    @Test void includesEmptyWeeksAndRoundsHalfUpRatherThanDroppingThem() throws Exception {
        four(0,0,0,2);
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.completedWeeks[0].minutes").value(0))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(1))
            .andExpect(jsonPath("$.data.deltaMinutes").value(-1));
    }

    @Test void emptyHistoryStillHasFourWeeksAndCanBeDownloaded() throws Exception {
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.completedWeeks.length()").value(4))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(0))
            .andExpect(jsonPath("$.data.deltaMinutes").value(0));
    }

    @Test void positiveAndNegativeChangesUseLastCompletedWeekAsBaseline() throws Exception {
        four(100,120,80,120);
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estimatedMinutes").value(105))
            .andExpect(jsonPath("$.data.deltaMinutes").value(-15));
        db.update("DELETE FROM focus_day_total");db.update("DELETE FROM focus_session");
        four(100,100,100,0);
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.estimatedMinutes").value(75))
            .andExpect(jsonPath("$.data.deltaMinutes").value(75));
    }

    @Test void businessMidnightSundayToMondayMovesTheWindowOnlyAfterWeekEnds() throws Exception {
        minutes(1001,"2026-11-22",100);
        ((MovingClock) clock).time.set(Instant.parse("2026-11-22T15:59:59Z"));
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.completedWeeks[3].to").value("2026-11-15"))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(0));
        ((MovingClock) clock).time.set(Instant.parse("2026-11-22T16:00:00Z"));
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.completedWeeks[3].to").value("2026-11-22"))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(25));
    }

    @Test void followsSubmittedSessionAndDailySubjectRoundingRules() throws Exception {
        row(1001,1,"2026-11-16",30000,"COMPLETED",5,true);
        row(1001,1,"2026-11-16",31000,"COMPLETED",5,true);
        row(1001,2,"2026-11-16",120000,"COMPLETED",5,true);
        row(1001,1,"2026-11-17",59000,"COMPLETED",5,true);
        row(1001,1,"2026-11-18",59000,"COMPLETED",5,true);
        row(1001,1,"2026-11-16",600000,"WAIT_RATING",null,false);
        row(1001,1,"2026-11-16",600000,"VOID",null,false);
        row(1001,1,"2026-11-16",600000,"COMPLETED",4,false);
        row(1001,1,"2026-11-16",600000,"COMPLETED",0,true);
        mvc.perform(get(URL).with(user("1001").roles("STUDENT")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.lastWeekMinutes").value(3))
            .andExpect(jsonPath("$.data.estimatedMinutes").value(1));
    }

    @Test void requiresCurrentEnabledStudentIdentity() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).with(user("2001").roles("TEACHER"))).andExpect(status().isForbidden());
        mvc.perform(get(URL).with(user("2001").roles("STUDENT"))).andExpect(status().isForbidden());
        db.update("UPDATE app_user SET enabled=FALSE WHERE id=1001");
        mvc.perform(get(URL).with(user("1001").roles("STUDENT"))).andExpect(status().isUnauthorized());
    }
}
