package edu.studytime;
import org.junit.jupiter.api.*;import static org.junit.jupiter.api.Assertions.*;
import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;import org.springframework.mock.web.MockHttpSession;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import edu.studytime.school.TeacherAccessPolicy;import edu.studytime.common.ApiException;
@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class MemberAIntegrationTest {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired PasswordEncoder passwords;@Autowired TeacherAccessPolicy policy;
 @BeforeEach void seed(){
  for(String t:new String[]{"focus_session","teacher_class","student_class","subject","class_group","app_user"})db.update("DELETE FROM "+t);
  var hash=passwords.encode("Demo@2026");
  for(int i=1;i<=10;i++)db.update("INSERT INTO app_user VALUES(?,?,?,?,?,?,?,TRUE)",1000+i,"student"+i,hash,"STUDENT","演示学生"+i,"Learner"+i,"learner"+i);
  db.update("INSERT INTO app_user VALUES(2001,'teacher',?,'TEACHER','演示教师',NULL,NULL,TRUE)",hash);
  db.update("INSERT INTO app_user VALUES(3001,'admin',?,'ADMIN','管理员',NULL,NULL,TRUE)",hash);
  db.update("INSERT INTO class_group VALUES(1,'六人班'),(2,'四人班'),(3,'非授权班')");
  for(int i=1;i<=10;i++)db.update("INSERT INTO student_class VALUES(?,?)",1000+i,i<=6?1:2);
  db.update("INSERT INTO teacher_class VALUES(2001,1),(2001,2)");
  db.update("INSERT INTO subject VALUES(1,'数学',TRUE,0),(2,'停用科目',FALSE,0)");
 }
 MockHttpSession login(String name)throws Exception{
  String body="{\"username\":\""+name+"\",\"password\":\"Demo@2026\"}";
  return (MockHttpSession)mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getRequest().getSession(false);
 }
 @Test void unauthenticatedDenied()throws Exception{mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());}
 @Test void passwordRejected()throws Exception{mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json").content("{\"username\":\"student1\",\"password\":\"bad\"}")).andExpect(status().isUnauthorized());}
 @Test void loginNeedsCsrf()throws Exception{mvc.perform(post("/api/v1/auth/login").contentType("application/json").content("{\"username\":\"student1\",\"password\":\"Demo@2026\"}")).andExpect(status().isForbidden());}
 @Test void profileNeverReturnsPassword()throws Exception{mvc.perform(get("/api/v1/auth/me").session(login("student1"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.passwordHash").doesNotExist()).andExpect(jsonPath("$.data.role").value("STUDENT"));}
 @Test void studentCannotManageSubjects()throws Exception{mvc.perform(post("/api/v1/admin/subjects").session(login("student1")).with(csrf()).contentType("application/json").content("{\"name\":\"英语\"}")).andExpect(status().isForbidden());}
 @Test void disabledSubjectHidden()throws Exception{mvc.perform(get("/api/v1/subjects").session(login("student1"))).andExpect(jsonPath("$.data.length()").value(1));}
 @Test void adminCreatesSubject()throws Exception{mvc.perform(post("/api/v1/admin/subjects").session(login("admin")).with(csrf()).contentType("application/json").content("{\"name\":\"英语\"}")).andExpect(status().isCreated());assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM subject WHERE name='英语'",Integer.class));}
 @Test void staleVersionRejected()throws Exception{
  var s=login("admin");var body="{\"name\":\"数学更新\",\"enabled\":true,\"version\":0}";
  mvc.perform(put("/api/v1/admin/subjects/1").session(s).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk());
  mvc.perform(put("/api/v1/admin/subjects/1").session(s).with(csrf()).contentType("application/json").content(body)).andExpect(status().isConflict());
 }
 @Test void teacherOnlySeesAuthorizedClasses()throws Exception{mvc.perform(get("/api/v1/teacher/classes").session(login("teacher"))).andExpect(jsonPath("$.data.length()").value(2));}
 @Test void crossClassDenied()throws Exception{mvc.perform(get("/api/v1/teacher/classes/3/statistics-access").session(login("teacher"))).andExpect(status().isForbidden());}
 @Test void fourDeniedFiveAllowed(){
  var ex=assertThrows(ApiException.class,()->policy.requireStatistics(2001,2));assertEquals("CLASS_TOO_SMALL",ex.code);
  db.update("UPDATE student_class SET class_id=2 WHERE student_id=1001");assertEquals(5,policy.requireStatistics(2001,2).studentCount());
 }
 @Test void waitingRatingGateRestored()throws Exception{
  db.update("INSERT INTO focus_session VALUES(88,1001,'WAIT_RATING')");
  mvc.perform(get("/api/v1/auth/me").session(login("student1"))).andExpect(jsonPath("$.data.nextAction").value("COMPLETE_RATING")).andExpect(jsonPath("$.data.activeFocus.id").value(88));
 }
 @Test void logoutInvalidates()throws Exception{var s=login("student1");mvc.perform(post("/api/v1/auth/logout").session(s).with(csrf())).andExpect(status().isOk());assertTrue(s.isInvalid());}
 @Test void changesOnlyOwnAlias()throws Exception{
  mvc.perform(put("/api/v1/student/me/alias").session(login("student1")).with(csrf()).contentType("application/json").content("{\"alias\":\"青松\",\"confirmAnonymous\":true}")).andExpect(status().isOk());
  assertEquals("青松",db.queryForObject("SELECT alias FROM app_user WHERE id=1001",String.class));
 }

 @Test void adminReassignsStudent()throws Exception{
  mvc.perform(put("/api/v1/admin/students/1001/class").session(login("admin")).with(csrf()).contentType("application/json").content("{\"classId\":2}")).andExpect(status().isOk());
  assertEquals(2,db.queryForObject("SELECT class_id FROM student_class WHERE student_id=1001",Integer.class));
 }
 @Test void invalidTeacherGrantKeepsPreviousAssignments()throws Exception{
  mvc.perform(put("/api/v1/admin/teachers/2001/classes").session(login("admin")).with(csrf()).contentType("application/json").content("{\"classIds\":[999]}")).andExpect(status().isNotFound());
  assertEquals(2,db.queryForObject("SELECT COUNT(*) FROM teacher_class WHERE teacher_id=2001",Integer.class));
 }
 @Test void studentCannotReassignClass()throws Exception{
  mvc.perform(put("/api/v1/admin/students/1001/class").session(login("student1")).with(csrf()).contentType("application/json").content("{\"classId\":2}")).andExpect(status().isForbidden());
 }

 @org.springframework.test.annotation.DirtiesContext(methodMode=org.springframework.test.annotation.DirtiesContext.MethodMode.BEFORE_METHOD)
 @Test void browserCsrfFlowWorks()throws Exception{
  var result=mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
  String token=com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(),"$.data.token");
  mvc.perform(post("/api/v1/auth/login").cookie(result.getResponse().getCookies()).header("X-XSRF-TOKEN",token).contentType("application/json").content("{\"username\":\"student1\",\"password\":\"Demo@2026\"}")).andExpect(status().isOk());
 }
 @Test void administratorCreatesClass()throws Exception{
  mvc.perform(post("/api/v1/admin/classes").session(login("admin")).with(csrf()).contentType("application/json").content("{\"name\":\"新班\"}")).andExpect(status().isOk());
  assertEquals(1,db.queryForObject("SELECT COUNT(*) FROM class_group WHERE name='新班'",Integer.class));
 }
 @Test void seedPasswordHashIsUsable()throws Exception{
  String sql=java.nio.file.Files.readString(java.nio.file.Path.of("../database/02_seed.sql"));
  var matcher=java.util.regex.Pattern.compile("\\$2[aby]\\$[0-9]{2}\\$[./A-Za-z0-9]{53}").matcher(sql);
  assertTrue(matcher.find());assertTrue(passwords.matches("Demo@2026",matcher.group()));
 }
}
