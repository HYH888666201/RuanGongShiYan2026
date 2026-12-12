package edu.studytime.cloud;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@SpringBootTest(properties={"CLOUD_ENABLED=true","CLOUD_SERVICE_TOKEN=unit-test-token","CLOUD_INTERNAL_SECRET=unit-test-secret","spring.datasource.url=jdbc:h2:mem:bridge;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"})
@ActiveProfiles("test")
class SubjectRatioBridgeTest {
 @Autowired SubjectRatioClient bridge;@Autowired CloudProperties config;@Autowired JdbcTemplate db;
 @MockitoBean FunctionGraphSubjectRatioClient nativeClient;
 @Test void configuredEnvironmentAliasesBindAndKeepExistingCContract(){
  assertThat(config.isEnabled()).isTrue();assertThat(config.getServiceToken()).isEqualTo("unit-test-token");assertThat(config.getInternalSharedSecret()).isEqualTo("unit-test-secret");
  db.update("DELETE FROM subject");db.update("INSERT INTO subject(id,name,enabled,version) VALUES (1,'数学',TRUE,0)");
  var from=LocalDate.parse("2026-12-01");var to=LocalDate.parse("2026-12-07");
  given(nativeClient.compute(any())).willReturn(new edu.studytime.cloud.dto.SubjectRatioResult("cloud-test-id","OK",from,to,50,List.of(new edu.studytime.cloud.dto.SubjectRatio(1,"数学",50,"100.00"))));
  var response=bridge.compute(new SubjectRatioClient.SubjectRatioRequest(from,to,List.of(new SubjectRatioClient.SubjectMinutes(1,50))));
  assertThat(response.requestId()).isEqualTo("cloud-test-id");assertThat(response.subjects().get(0).ratioPercent()).isEqualTo("100.00");
  var captor=org.mockito.ArgumentCaptor.forClass(edu.studytime.cloud.dto.SubjectRatioRequest.class);verify(nativeClient).compute(captor.capture());
  assertThat(captor.getValue().requestId()).isNotBlank();assertThat(captor.getValue().subjects().get(0).subjectName()).isEqualTo("数学");assertThat(captor.getValue().totalMinutes()).isEqualTo(50);
 }
}
