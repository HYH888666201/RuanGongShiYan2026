package edu.studytime.cloud;

import edu.studytime.cloud.dto.SubjectMinutes;
import edu.studytime.cloud.dto.SubjectRatioRequest;
import edu.studytime.common.ApiException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class FunctionGraphTransportTest {
    final CloudProperties config=new CloudProperties();
    final RestClient.Builder builder=RestClient.builder();
    final MockRestServiceServer server=MockRestServiceServer.bindTo(builder).build();
    FunctionGraphSubjectRatioClient client(){config.setEnabled(true);config.setInvokeMode("APIG");config.setSubjectRatioUrl("https://cloud.invalid/ratio");config.setServiceToken("test-token");return new FunctionGraphSubjectRatioClient(config,builder.build());}
    SubjectRatioRequest request(){return new SubjectRatioRequest("test-request",LocalDate.parse("2026-12-01"),LocalDate.parse("2026-12-07"),150,List.of(new SubjectMinutes(1,"数学",100),new SubjectMinutes(2,"英语",50)));}
    String result(){return """
        {"cloudRequestId":"cloud-request-test","status":"OK","from":"2026-12-01","to":"2026-12-07","totalMinutes":150,"ratios":[{"subjectId":1,"minutes":100,"ratioPercent":"66.67"},{"subjectId":2,"minutes":50,"ratioPercent":"33.33"}]}
        """;}
    @Test void postsTokenAndStableRequestThenParsesCloudResponse(){
        server.expect(requestTo("https://cloud.invalid/ratio")).andExpect(method(HttpMethod.POST)).andExpect(header("Authorization","Bearer test-token")).andExpect(jsonPath("$.requestId").value("test-request")).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON));
        var r=client().compute(request());assertThat(r.cloudRequestId()).isEqualTo("cloud-request-test");assertThat(r.ratios().get(0).ratioPercent()).isEqualTo("66.67");server.verify();
    }
    @Test void retriesServerFailureAtMostTwiceWithSamePayload(){
        for(int i=0;i<2;i++)server.expect(requestTo("https://cloud.invalid/ratio")).andExpect(jsonPath("$.requestId").value("test-request")).andRespond(withServerError());
        server.expect(requestTo("https://cloud.invalid/ratio")).andExpect(jsonPath("$.requestId").value("test-request")).andRespond(withSuccess(result(),MediaType.APPLICATION_JSON));
        assertThat(client().compute(request()).totalMinutes()).isEqualTo(150);server.verify();
    }
    @Test void doesNotRetryClientRejection(){
        server.expect(requestTo("https://cloud.invalid/ratio")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class).satisfies(e->assertThat(((ApiException)e).status).isEqualTo(502));server.verify();
    }
    @Test void rejectsDuplicateCloudSubjects(){
        server.expect(requestTo("https://cloud.invalid/ratio")).andRespond(withSuccess(result().replace("\"subjectId\":2,\"minutes\":50","\"subjectId\":1,\"minutes\":100"),MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class);server.verify();
    }
    @Test void rejectsFractionalCloudTotalAndWrongDate(){
        server.expect(requestTo("https://cloud.invalid/ratio")).andRespond(withSuccess(result().replace("\"totalMinutes\":150","\"totalMinutes\":150.5"),MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class);server.verify();
    }
    @Test void rejectsNonTwoDecimalPercent(){
        server.expect(requestTo("https://cloud.invalid/ratio")).andRespond(withSuccess(result().replace("66.67","66.7"),MediaType.APPLICATION_JSON));
        assertThatThrownBy(()->client().compute(request())).isInstanceOf(ApiException.class);server.verify();
    }
}
