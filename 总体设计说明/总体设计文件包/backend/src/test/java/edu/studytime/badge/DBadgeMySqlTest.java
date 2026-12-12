package edu.studytime.badge;

import java.time.*;
import java.util.UUID;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import(DBadgeMySqlTest.Time.class)
@EnabledIfEnvironmentVariable(named="B_MYSQL_QA",matches="true")
class DBadgeMySqlTest {
 static final AtomicInteger IDS=new AtomicInteger();
 static class MutableClock extends Clock { Instant value=Instant.parse("2026-12-11T04:00:00Z"); public ZoneId getZone(){return ZoneId.of("Asia/Shanghai");}public Clock withZone(ZoneId z){return this;}public Instant instant(){return value;} }
 @TestConfiguration(proxyBeanMethods=false) static class Time {@Bean MutableClock testClock(){return new MutableClock();}}
 @Autowired JdbcTemplate db;@Autowired MockMvc mvc;@Autowired BadgeCheckService service;@Autowired MutableClock clock;
 long user,task;
 @BeforeEach void seed(){
  String name=db.queryForObject("SELECT DATABASE()",String.class);
  if(name==null||!(name.endsWith("_qa")||name.endsWith("_test")))throw new IllegalStateException("Dedicated QA database required");
  clock.value=Instant.parse("2026-12-11T04:00:00Z");user=80000+IDS.incrementAndGet()*10L;task=user*10;
  db.update("INSERT INTO app_user(id,username,password_hash,role,display_name,enabled) SELECT ?,?,password_hash,'STUDENT','D QA',TRUE FROM app_user WHERE id=1001",user,"dqa"+user);
  db.update("INSERT INTO study_task(id,user_id,subject_id,title,planned_duration_ms,created_at) VALUES (?,?,1,'D QA',1500000,?)",task,user,LocalDateTime.of(2026,12,1,1,0));
 }
 void day(int n,String date){
  long id=user*100+n;LocalDate d=LocalDate.parse(date);LocalDateTime start=d.atTime(1,0),end=start.plusMinutes(25);
  db.update("INSERT INTO focus_session(id,user_id,task_id,subject_id,planned_duration_ms,status,started_at,timer_ended_at,completed_at,rating,rating_submitted_at,effective_total_ms,badge_date) VALUES (?,?,?,1,1500000,'COMPLETED',?,?,?,5,?,1500000,?)",id,user,task,start,end,end,end,d);
  db.update("INSERT INTO focus_day_total(session_id,business_date,user_id,subject_id,effective_ms) VALUES (?,?,?,1,1500000)",id,d,user);
 }
 BadgeCheckSummary check(String date){return service.check(new BadgeCheckRequest("d-qa:"+UUID.randomUUID(),LocalDate.parse(date),"SCHEDULED"));}
 int awards(){return db.queryForObject("SELECT COUNT(*) FROM badge_award WHERE user_id=?",Integer.class,user);}
 @Test void realAIdentityAndDisabledUserAreEnforced()throws Exception{
  mvc.perform(get("/api/v1/student/badges").with(user(""+user).roles("STUDENT"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.awards.length()").value(0));
  db.update("UPDATE app_user SET enabled=FALSE WHERE id=?",user);
  mvc.perform(get("/api/v1/student/badges").with(user(""+user).roles("STUDENT"))).andExpect(status().isUnauthorized());
 }
 @Test void cutoffAndVoidRowsDoNotEarnAwards(){
  for(int d=5;d<=11;d++)day(d,"2026-12-"+String.format("%02d",d));
  check("2026-12-11");assertThat(awards()).isZero();
  assertThatThrownBy(()->db.update("UPDATE focus_session SET rating=NULL,rating_submitted_at=NULL WHERE user_id=?",user))
      .isInstanceOf(org.springframework.dao.DataAccessException.class);
  db.update("UPDATE focus_session SET status='VOID',rating=NULL,rating_submitted_at=NULL WHERE user_id=?",user);
  check("2026-12-12");assertThat(awards()).isZero();
 }
 @Test void backfillMergesRoundsAndKeepsSnapshots()throws Exception{
  for(int d:new int[]{1,2,3,5,6,7,8})day(d,"2026-12-"+String.format("%02d",d));
  check("2026-12-09");assertThat(awards()).isZero();
  long rule=db.queryForObject("SELECT rule_version_id FROM badge_streak WHERE user_id=? AND first_date='2026-12-01'",Long.class,user);
  // A rule change after the current round began must not replace its bound version.
  clock.value=Instant.parse("2026-12-09T04:00:00Z");
  mvc.perform(post("/api/v1/admin/badge-rules").with(user("3001").roles("ADMIN")).with(csrf()).contentType("application/json").header("Idempotency-Key",UUID.randomUUID().toString()).content("{\"consecutiveDays\":2,\"name\":\"QA new rule\",\"description\":\"next cycle\"}")).andExpect(status().isCreated());
  day(4,"2026-12-04");clock.value=Instant.parse("2026-12-11T04:00:00Z");
  var request=new BadgeCheckRequest("d-qa:"+UUID.randomUUID(),LocalDate.parse("2026-12-11"),"SCHEDULED");var first=service.check(request);assertThat(service.check(request)).isEqualTo(first);
  assertThat(awards()).isEqualTo(1);
  assertThat(db.queryForObject("SELECT rule_version_id FROM badge_award WHERE user_id=?",Long.class,user)).isEqualTo(rule);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM badge_streak WHERE user_id=? AND merged_into_id IS NULL",Integer.class,user)).isEqualTo(1);
  String snapshot=db.queryForObject("SELECT name_snapshot FROM badge_award WHERE user_id=?",String.class,user);
  day(10,"2026-12-10");day(11,"2026-12-11");clock.value=Instant.parse("2026-12-12T04:00:00Z");check("2026-12-12");
  assertThat(awards()).isEqualTo(2);
  assertThat(db.queryForObject("SELECT name_snapshot FROM badge_award WHERE user_id=? ORDER BY id LIMIT 1",String.class,user)).isEqualTo(snapshot);
 }
 @Test void parallelChecksDoNotDuplicateOneRound()throws Exception{
  for(int d=1;d<=7;d++)day(d,"2026-12-"+String.format("%02d",d));
  try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
   var a=pool.submit(()->check("2026-12-11"));var b=pool.submit(()->check("2026-12-11"));
   assertThat(a.get().status()).isEqualTo("SUCCEEDED");assertThat(b.get().status()).isEqualTo("SUCCEEDED");
  }
  assertThat(awards()).isEqualTo(1);
 }
 @Test void sameJobConcurrentCallsProduceOneResult()throws Exception{
  for(int d=1;d<=7;d++)day(d,"2026-12-"+String.format("%02d",d));
  var request=new BadgeCheckRequest("d-same:"+UUID.randomUUID(),LocalDate.parse("2026-12-11"),"SCHEDULED");
  java.util.concurrent.Callable<Object> run=()->{try{return service.check(request);}catch(edu.studytime.common.ApiException e){return e;}};
  try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
   var a=pool.submit(run);var b=pool.submit(run);var results=List.of(a.get(),b.get());
   assertThat(results.stream().filter(x->x instanceof BadgeCheckSummary).count()).isGreaterThanOrEqualTo(1);
   for(var result:results){
    if(result instanceof edu.studytime.common.ApiException error)assertThat(error.status).isEqualTo(409);
    else assertThat(((BadgeCheckSummary)result).status()).isEqualTo("SUCCEEDED");
   }
  }
  assertThat(awards()).isEqualTo(1);
  assertThat(db.queryForObject("SELECT COUNT(*) FROM cloud_job_run WHERE job_key=? AND status='SUCCEEDED'",Integer.class,request.jobKey())).isEqualTo(1);
 }
}
