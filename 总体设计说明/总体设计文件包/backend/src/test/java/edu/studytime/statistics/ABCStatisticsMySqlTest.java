package edu.studytime.statistics;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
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
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Only use a disposable, independently initialized MySQL database. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ABCStatisticsMySqlTest.Time.class)
@EnabledIfEnvironmentVariable(named="B_MYSQL_QA",matches="true")
class ABCStatisticsMySqlTest {
    static final Clock CLOCK=Clock.fixed(Instant.parse("2026-12-08T16:14:30Z"),ZoneOffset.UTC);
    static final AtomicInteger SEQUENCE=new AtomicInteger();
    @TestConfiguration(proxyBeanMethods=false) static class Time { @Bean Clock abcClock(){return CLOCK;} }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    long student,teacher,classId,fifth;
    @BeforeEach void fixtures(){
        String database=db.queryForObject("SELECT DATABASE()",String.class);
        if(database==null || !(database.endsWith("_qa")||database.endsWith("_test")))
            throw new IllegalStateException("Dedicated _qa or _test database required");
        classId=70000+SEQUENCE.incrementAndGet()*10L;student=classId+1;teacher=classId+6;fifth=classId+5;
        db.update("INSERT INTO class_group(id,name) VALUES (?,?)",classId,"ABC QA "+classId);
        for(long id=student;id<=fifth;id++){
            db.update("INSERT INTO app_user(id,username,password_hash,role,display_name,alias,alias_sort_key,enabled) SELECT ?,?,password_hash,'STUDENT','QA Student',?,?,TRUE FROM app_user WHERE id=1001",id,"qa"+id,"QA"+id,"qa"+id);
            if(id!=fifth)db.update("INSERT INTO student_class(student_id,class_id) VALUES (?,?)",id,classId);
        }
        db.update("INSERT INTO app_user(id,username,password_hash,role,display_name,enabled) SELECT ?,?,password_hash,'TEACHER','QA Teacher',TRUE FROM app_user WHERE id=1001",teacher,"qa"+teacher);
        db.update("INSERT INTO teacher_class(teacher_id,class_id) VALUES (?,?)",teacher,classId);
    }
    JsonNode postStudent(String path,String body,String key)throws Exception{
        var request=post("/api/v1/student"+path).with(user(""+student).roles("STUDENT")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body);
        if(key!=null)request.header("Idempotency-Key",key);
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }
    String key(){return UUID.randomUUID().toString();}
    long task()throws Exception{return postStudent("/tasks","{\"title\":\"ABC integration\",\"subjectId\":1,\"plannedDurationMs\":900000}",null).path("id").asLong();}
    long start(long task)throws Exception{return postStudent("/focus","{\"taskId\":"+task+"}",key()).path("id").asLong();}
    void finish(long id)throws Exception{
        LocalDateTime now=LocalDateTime.now(CLOCK),began=now.minusMinutes(15);
        db.update("UPDATE focus_segment SET started_at=? WHERE session_id=?",began,id);
        db.update("UPDATE focus_session SET started_at=?,last_seen_at=? WHERE id=?",began,now,id);
        assertThat(postStudent("/focus/"+id+"/finish","{}",null).path("status").asText()).isEqualTo("WAIT_RATING");
    }
    JsonNode stats(String from,String to)throws Exception{
        return json.readTree(mvc.perform(get("/api/v1/student/statistics").with(user(""+student).roles("STUDENT")).param("from",from).param("to",to)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }
    @Test void bRatingCreatesOneCStatisticAndVoidCreatesNone()throws Exception{
        long t=task(),id=start(t);finish(id);
        assertThat(stats("2026-12-08","2026-12-09").path("totalMinutes").asLong()).isZero();
        String k=key();String payload="{\"rating\":4}";
        postStudent("/focus/"+id+"/rating",payload,k);postStudent("/focus/"+id+"/rating",payload,k);
        var s=stats("2026-12-08","2026-12-09");
        assertThat(s.path("totalMinutes").asLong()).isEqualTo(14);
        assertThat(s.path("ratioStatus").asText()).isEqualTo("UNAVAILABLE");
        assertThat(s.path("ratioError").path("code").asText()).isEqualTo("RATIO_NOT_CONFIGURED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM focus_day_total WHERE session_id=?",Integer.class,id)).isEqualTo(2);
        long invalid=start(t);postStudent("/focus/"+invalid+"/void","{}",null);
        assertThat(stats("2026-12-08","2026-12-09").path("totalMinutes").asLong()).isEqualTo(14);
    }
    @Test void twoBCrossDayRecordsAccumulateBeforeDailyRounding()throws Exception{
        long t=task();
        for(int i=0;i<2;i++){long id=start(t);finish(id);postStudent("/focus/"+id+"/rating","{\"rating\":5}",key());}
        assertThat(stats("2026-12-08","2026-12-08").path("totalMinutes").asLong()).isEqualTo(1);
        assertThat(stats("2026-12-09","2026-12-09").path("totalMinutes").asLong()).isEqualTo(29);
        var range=stats("2026-12-08","2026-12-09");
        assertThat(range.path("totalMinutes").asLong()).isEqualTo(30);
        assertThat(range.path("weekComparison").path("currentWeek").path("minutes").asLong()).isEqualTo(30);
        mvc.perform(get("/api/v1/student/statistics").with(user(""+fifth).roles("STUDENT")).param("from","2026-12-08").param("to","2026-12-09"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalMinutes").value(0));
    }
    @Test void realSchemaEnforcesFourFiveStudentGateAndAnonymousOutput()throws Exception{
        String path="/api/v1/teacher/classes/"+classId+"/statistics";
        mvc.perform(get(path).with(user(""+teacher).roles("TEACHER"))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CLASS_TOO_SMALL")).andExpect(jsonPath("$.data").doesNotExist());
        db.update("INSERT INTO student_class(student_id,class_id) VALUES (?,?)",fifth,classId);
        long id=start(task());finish(id);postStudent("/focus/"+id+"/rating","{\"rating\":4}",key());
        mvc.perform(get(path).with(user(""+teacher).roles("TEACHER")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalMinutes").value(14)).andExpect(jsonPath("$.data.ranking.length()").value(5))
            .andExpect(jsonPath("$.data.ranking[0].minutes").value(14)).andExpect(jsonPath("$.data.ranking[0].userId").doesNotExist()).andExpect(jsonPath("$.data.ranking[0].displayName").doesNotExist()).andExpect(jsonPath("$.data.ranking[0].sortKey").doesNotExist());
        mvc.perform(get("/api/v1/teacher/classes/1/statistics").with(user(""+teacher).roles("TEACHER"))).andExpect(status().isForbidden());
    }
}
