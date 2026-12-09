package edu.studytime.focus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

/** Uses real A login and real MySQL; never enabled against the normal development database. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="B_MYSQL_QA", matches="true")
class ABLoginMySqlTest {
 @Autowired MockMvc mvc;
 @Autowired ObjectMapper json;
 @Autowired JdbcTemplate db;
 void isolated() {
  String dbName=db.queryForObject("SELECT DATABASE()",String.class);
  if(dbName==null || !(dbName.endsWith("_qa")||dbName.endsWith("_test")))
   throw new IllegalStateException("Use a dedicated database ending in _qa or _test");
 }
 MockHttpSession login(String username)throws Exception{
  return (MockHttpSession)mvc.perform(post("/api/v1/auth/login").with(csrf()).contentType("application/json")
   .content(json.writeValueAsString(java.util.Map.of("username",username,"password","Demo@2026"))))
   .andExpect(status().isOk()).andReturn().getRequest().getSession(false);
 }
 @Test void realLoginResolvesNumericIdAndRestSurvivesLogout()throws Exception{
  isolated();
  var first=login("student05");
  mvc.perform(get("/api/v1/auth/me").session(first)).andExpect(jsonPath("$.data.id").value(1005));
  var response=mvc.perform(post("/api/v1/student/rest").session(first).with(csrf()))
   .andExpect(status().isOk()).andReturn();
  JsonNode rest=json.readTree(response.getResponse().getContentAsString()).path("data");
  mvc.perform(post("/api/v1/auth/logout").session(first).with(csrf())).andExpect(status().isOk());
  var second=login("student05");
  var recovered=mvc.perform(get("/api/v1/student/rest").session(second)).andExpect(status().isOk()).andReturn();
  assertThat(json.readTree(recovered.getResponse().getContentAsString()).path("data")).isEqualTo(rest);
  mvc.perform(get("/api/v1/student/rest").session(login("student06")))
   .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
  assertThat(db.queryForObject("SELECT COUNT(*) FROM rest_state WHERE user_id=1005",Integer.class)).isEqualTo(1);
 }
 @Test void realTeacherAndCsrfRemainProtected()throws Exception{
  isolated();
  mvc.perform(get("/api/v1/student/tasks").session(login("teacher01"))).andExpect(status().isForbidden());
  mvc.perform(get("/api/v1/student/tasks")).andExpect(status().isUnauthorized());
  mvc.perform(post("/api/v1/student/rest").session(login("student06"))).andExpect(status().isForbidden());
 }
 @Test void disabledStudentCannotReuseAnExistingSession()throws Exception{
  isolated();var session=login("student08");
  db.update("UPDATE app_user SET enabled=FALSE WHERE id=1008");
  try {mvc.perform(get("/api/v1/student/tasks").session(session)).andExpect(status().isUnauthorized());}
  finally {db.update("UPDATE app_user SET enabled=TRUE WHERE id=1008");}
 }
}
