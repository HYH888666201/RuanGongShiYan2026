package edu.studytime.focus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FocusMySqlTest.FixedTime.class)
@EnabledIfEnvironmentVariable(named = "B_MYSQL_QA", matches = "true")
class FocusMySqlTest {
    private static final String BASE = "/api/v1/student";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T05:00:00Z"), ZoneOffset.UTC);

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedTime {
        @Bean Clock focusTestClock() { return CLOCK; }
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    @Test
    void scopesAccessAndValidatesTask() throws Exception {
        mvc.perform(get(BASE + "/tasks").accept(MediaType.APPLICATION_JSON)).andExpect(status().isUnauthorized());
        mvc.perform(get(BASE + "/tasks").with(user("teacher01")).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        submit("student01", "/tasks", "{\"title\":\"非法长度\",\"subjectId\":1,\"plannedDurationMs\":899999}", null)
                .andExpect(status().isBadRequest());
        submit("student01", "/tasks", "{\"title\":\"停用科目\",\"subjectId\":4}", null)
                .andExpect(status().isBadRequest());
        JsonNode task = data(submit("student01", "/tasks", "{\"title\":\"默认时长\",\"subjectId\":1}", null));
        assertThat(task.path("plannedDurationMs").asLong()).isEqualTo(1_500_000);
        submit("student02", "/focus", "{\"taskId\":" + task.path("id").asLong() + "}", key())
                .andExpect(status().isNotFound());
    }

    @Test
    void mergesOnePauseAndVoidsOnlyAfterTheFourthPause() throws Exception {
        long task = newTask("student02", 900_000);
        long id = started("student02", task, key()).path("id").asLong();
        for (int count = 1; count <= 4; count++) {
            String event = key();
            String body = "{\"eventKey\":\"" + event + "\",\"triggerKind\":\"VISIBILITY\"}";
            JsonNode paused = data(submit("student02", "/focus/" + id + "/pause", body, null));
            assertThat(paused.path("pauseCount").asInt()).isEqualTo(count);
            JsonNode duplicate = data(submit("student02", "/focus/" + id + "/pause", body, null));
            assertThat(duplicate.path("pauseCount").asInt()).isEqualTo(count);
            if (count < 4) {
                assertThat(paused.path("status").asText()).isEqualTo("PAUSED");
                submit("student02", "/focus/" + id + "/resume", "{}", null)
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RUNNING"));
            } else {
                assertThat(paused.path("status").asText()).isEqualTo("VOID");
                assertThat(paused.path("voidReason").asText()).isEqualTo("PAUSE_COUNT_LIMIT");
            }
        }
        assertThat(db.queryForObject("SELECT COUNT(*) FROM focus_day_total WHERE session_id=?", Integer.class, id))
                .isZero();
    }

    @Test
    void savesOnlyRatedFocusAndAcknowledgesOneReminder() throws Exception {
        LocalDate today = LocalDate.now(CLOCK.withZone(ZoneId.of("Asia/Shanghai")));
        long task = newTask("student03", 900_000);
        seedToday(1003, task, today);
        String startKey = key();
        JsonNode focus = started("student03", task, startKey);
        long id = focus.path("id").asLong();
        assertThat(started("student03", task, startKey).path("id").asLong()).isEqualTo(id);
        submit("student03", "/focus", "{\"taskId\":9999}", startKey)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        submit("student03", "/focus/" + id + "/finish", "{}", null)
                .andExpect(status().isConflict());
        mature(id, 900_000);
        JsonNode pending = data(submit("student03", "/focus/" + id + "/finish", "{}", null));
        assertThat(pending.path("status").asText()).isEqualTo("WAIT_RATING");
        submit("student03", "/rest", null, null).andExpect(status().isConflict());
        submit("student03", "/focus/" + id + "/rating", "{\"rating\":4.5}", key()).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM focus_day_total WHERE session_id=?", Integer.class, id))
                .isZero();
        String ratingKey = key();
        String rating = "{\"rating\":4,\"version\":" + pending.path("version").asInt() + "}";
        JsonNode complete = data(submit("student03", "/focus/" + id + "/rating", rating, ratingKey));
        assertThat(complete.path("effectiveTotalMs").asLong()).isEqualTo(900_000);
        assertThat(complete.path("badgeDate").asText()).isEqualTo(today.toString());
        assertThat(data(submit("student03", "/focus/" + id + "/rating", rating, ratingKey))).isEqualTo(complete);
        submit("student03", "/focus/" + id + "/rating", rating.replace("\"rating\":4", "\"rating\":5"), ratingKey)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IDEMPOTENCY_CONFLICT"));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM focus_day_total WHERE session_id=?", Integer.class, id))
                .isEqualTo(1);
        mvc.perform(get(BASE + "/reminders").with(user("student03")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].businessDate").value(today.toString()));
        String ack = "/reminders/" + today + "/ack";
        JsonNode acknowledged = data(submit("student03", ack, null, null));
        assertThat(acknowledged.path("popupShownAt").asText()).isNotBlank();
        assertThat(data(submit("student03", ack, null, null))).isEqualTo(acknowledged);
        long next = started("student03", task, key()).path("id").asLong();
        mature(next, 900_000);
        submit("student03", "/focus/" + next + "/finish", "{}", null).andExpect(status().isOk());
        submit("student03", "/focus/" + next + "/rating", "{\"rating\":5}", key()).andExpect(status().isOk());
        assertThat(db.queryForObject("SELECT COUNT(*) FROM rest_reminder WHERE user_id=1003 AND business_date=?",
                Integer.class, today)).isEqualTo(1);
    }

    @Test
    void recoversAtLastHeartbeatAndEnforcesCumulativeDuration() throws Exception {
        long id = started("student04", newTask("student04", 900_000), key()).path("id").asLong();
        LocalDateTime began = LocalDateTime.now(CLOCK).minusSeconds(30);
        db.update("UPDATE focus_segment SET started_at=? WHERE session_id=?", began, id);
        db.update("UPDATE focus_session SET started_at=?,last_seen_at=? WHERE id=?", began, began.plusSeconds(2), id);
        JsonNode recovered = data(submit("student04", "/focus/recover", null, null));
        assertThat(recovered.path("status").asText()).isEqualTo("PAUSED");
        assertThat(recovered.path("effectiveTotalMs").asLong()).isEqualTo(2000);
        db.update("UPDATE pause_event SET started_at=? WHERE session_id=?", LocalDateTime.now(CLOCK).minusSeconds(91), id);
        JsonNode expired = data(submit("student04", "/focus/" + id + "/resume", "{}", null));
        assertThat(expired.path("status").asText()).isEqualTo("VOID");
        assertThat(expired.path("voidReason").asText()).isEqualTo("PAUSE_DURATION_LIMIT");
    }

    private long newTask(String username, long duration) throws Exception {
        return data(submit(username, "/tasks",
                "{\"title\":\"T05 运行核对\",\"subjectId\":1,\"plannedDurationMs\":" + duration + "}", null))
                .path("id").asLong();
    }

    private JsonNode started(String username, long task, String key) throws Exception {
        return data(submit(username, "/focus", "{\"taskId\":" + task + "}", key));
    }

    private ResultActions submit(String username, String path, String body, String key) throws Exception {
        MockHttpServletRequestBuilder request = post(BASE + path).with(user(username)).with(csrf())
                .accept(MediaType.APPLICATION_JSON);
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        if (key != null) request.header("Idempotency-Key", key);
        return mvc.perform(request);
    }

    private JsonNode data(ResultActions result) throws Exception {
        return json.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    private void mature(long id, long duration) {
        LocalDateTime now = LocalDateTime.now(CLOCK);
        LocalDateTime began = now.minusNanos((duration + 500) * 1_000_000);
        db.update("UPDATE focus_segment SET started_at=? WHERE session_id=?", began, id);
        db.update("UPDATE focus_session SET started_at=?,last_seen_at=? WHERE id=?", began, now, id);
    }

    private void seedToday(long owner, long task, LocalDate day) {
        LocalDateTime start = day.atTime(1, 0).atZone(ZoneId.of("Asia/Shanghai"))
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        for (int minutes : new int[]{45, 45, 45, 30}) {
            LocalDateTime end = start.plusMinutes(minutes);
            long duration = minutes * 60_000L;
            db.update("""
                    INSERT INTO focus_session (user_id,task_id,subject_id,planned_duration_ms,status,
                        started_at,timer_ended_at,completed_at,rating,rating_submitted_at,effective_total_ms,badge_date)
                    VALUES (?,?,1,?,'COMPLETED',?,?,?,4,?,?,?)
                    """, owner, task, duration, start, end, end, end, duration, day);
            Long id = db.queryForObject("SELECT MAX(id) FROM focus_session WHERE user_id=? AND task_id=?", Long.class, owner, task);
            db.update("INSERT INTO focus_segment (session_id,seq,started_at,ended_at) VALUES (?,1,?,?)", id, start, end);
            db.update("""
                    INSERT INTO focus_day_total (session_id,business_date,user_id,subject_id,effective_ms) VALUES (?,?,?,1,?)
                    """, id, day, owner, duration);
            start = end;
        }
    }

    private static String key() { return UUID.randomUUID().toString(); }
}
