package edu.studytime.cloud;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.studytime.cloud.dto.SubjectMinutes;
import edu.studytime.cloud.dto.SubjectRatioRequest;
import edu.studytime.common.ApiException;
import java.time.LocalDate;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FunctionGraphNativeInvokeTest {
 static final String URN="urn:fss:cn-north-4:0123456789abcdef0123456789abcdef:function:default:studytime-subject-ratio:latest";
 static final String URL="https://functiongraph.cn-north-4.myhuaweicloud.com/v2/0123456789abcdef0123456789abcdef/fgs/functions/"+URN+"/invocations";
 static final String PLATFORM="12345678-1234-1234-1234-123456789abc";
 final CloudProperties config=new CloudProperties();final RestClient.Builder builder=RestClient.builder();
 final MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();
 FunctionGraphSubjectRatioClient client(){config.setEnabled(true);return new FunctionGraphSubjectRatioClient(config,builder.build());}
 FunctionGraphNativeInvokeTest(){config.setFunctionUrn(URN);config.setAuthToken("unit-native-token");}
 SubjectRatioRequest request(){return new SubjectRatioRequest("business-request",LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-07"),50,List.of(new SubjectMinutes(1,"数学",50)));}
 String result(){return "{\"cloudRequestId\":\""+PLATFORM+"\",\"status\":\"OK\",\"from\":\"2026-12-01\",\"to\":\"2026-12-07\",\"totalMinutes\":50,\"ratios\":[{\"subjectId\":1,\"minutes\":50,\"ratioPercent\":\"100.00\"}]}";}
 String json(Object value)throws Exception{return new ObjectMapper().writeValueAsString(value);}
 void invalid(){assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).status).isEqualTo(502));server.verify();}
 @Test void sendsProjectTokenAndVersionWithoutBearer(){
  server.expect(requestTo(URL)).andExpect(header("X-Auth-Token","unit-native-token")).andExpect(header("X-CFF-Request-Version","v1")).andExpect(headerDoesNotExist("Authorization")).andExpect(jsonPath("$.requestId").value("business-request")).andExpect(jsonPath("$.httpMethod").doesNotExist()).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON).header("X-Cff-Request-Id",PLATFORM));
  assertThat(client().compute(request()).cloudRequestId()).isEqualTo(PLATFORM);server.verify();
 }
 @Test void unwrapsV1ResultString()throws Exception{
  server.expect(requestTo(URL)).andRespond(withSuccess(json(Map.of("request_id",PLATFORM,"status",200,"result",result())),MediaType.APPLICATION_JSON));
  assertThat(client().compute(request()).ratios().get(0).ratioPercent()).isEqualTo("100.00");server.verify();
 }
 @Test void unwrapsNestedHttpAndBase64Body()throws Exception{
  var nested=Map.of("statusCode",200,"isBase64Encoded",true,"body",Base64.getEncoder().encodeToString(result().getBytes(StandardCharsets.UTF_8)));
  server.expect(requestTo(URL)).andRespond(withSuccess(json(Map.of("request_id",PLATFORM,"status",200,"result",json(nested))),MediaType.APPLICATION_JSON));
  assertThat(client().compute(request()).totalMinutes()).isEqualTo(50);server.verify();
 }
 @Test void rejectsMissingTokenBeforeHttp(){config.setAuthToken("");assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).code).isEqualTo("CLOUD_AUTH_REQUIRED"));server.verify();}
 @Test void reportsExpiredTokenWithoutRetry(){server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).code).isEqualTo("CLOUD_AUTH_REQUIRED"));server.verify();}
 @Test void reportsForbiddenWithoutRetry(){server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.FORBIDDEN));assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).status).isEqualTo(503));server.verify();}
 @Test void rejectsFunctionFailureHeaderEvenWhenHttp200(){server.expect(requestTo(URL)).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON).header("X-Func-Err-Code","1"));invalid();}
 @Test void rejectsOuterFailureStatus()throws Exception{server.expect(requestTo(URL)).andRespond(withSuccess(json(Map.of("request_id",PLATFORM,"status",500,"result",result())),MediaType.APPLICATION_JSON));invalid();}
 @Test void rejectsMismatchedPlatformId(){server.expect(requestTo(URL)).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON).header("X-Cff-Request-Id","different"));invalid();}
 @Test void rejectsMissingPlatformId(){server.expect(requestTo(URL)).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON));invalid();}
 @Test void rejectsInvalidUrnBeforeHttp(){config.setFunctionUrn("invalid");assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class);server.verify();}
 @Test void refusesSendingTokenToUnrelatedEndpoint(){config.setFunctiongraphEndpoint("https://untrusted.invalid");assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class);server.verify();}
 @Test void retries503WithSameBusinessRequest(){
  for(int i=0;i<2;i++)server.expect(requestTo(URL)).andExpect(jsonPath("$.requestId").value("business-request")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
  server.expect(requestTo(URL)).andExpect(jsonPath("$.requestId").value("business-request")).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON).header("X-Cff-Request-Id",PLATFORM));
  assertThat(client().compute(request()).totalMinutes()).isEqualTo(50);server.verify();
 }
 @Test void rejectsMalformedResultJson()throws Exception{server.expect(requestTo(URL)).andRespond(withSuccess(json(Map.of("request_id",PLATFORM,"status",200,"result","not json")),MediaType.APPLICATION_JSON));invalid();}
 @Test void rejectsNestedHttpFailure()throws Exception{server.expect(requestTo(URL)).andRespond(withSuccess(json(Map.of("statusCode",500,"body",result())),MediaType.APPLICATION_JSON).header("X-Cff-Request-Id",PLATFORM));invalid();}

 @Test void acceptsEmptyErrorFieldsOnSuccessfulEnvelope() throws Exception {
  server.expect(requestTo(URL)).andRespond(withSuccess(
   json(Map.of("request_id", PLATFORM, "status", 200, "result", result(),
               "error_code", "", "error_msg", "", "errorMessage", "")),
   MediaType.APPLICATION_JSON));
  assertThat(client().compute(request()).totalMinutes()).isEqualTo(50);
  server.verify();
 }
}
