package edu.studytime.cloud;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import edu.studytime.cloud.dto.SubjectMinutes;
import edu.studytime.cloud.dto.SubjectRatioRequest;
import edu.studytime.cloud.dto.SubjectRatioResult;
import edu.studytime.common.ApiException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class FunctionGraphSubjectRatioClientTest {

    private final RestClient restClient = mock(RestClient.class);
    private final CloudProperties properties = new CloudProperties();

    private FunctionGraphSubjectRatioClient client() {
        return new FunctionGraphSubjectRatioClient(properties, restClient);
    }

    private SubjectRatioRequest request(int total, List<SubjectMinutes> subjects) {
        return new SubjectRatioRequest("req-1", LocalDate.parse("2026-11-02"),
                LocalDate.parse("2026-11-08"), total, subjects);
    }

    @Test
    void emptyRangeShortCircuitsWithoutCloudCall() {
        SubjectRatioResult result = client().compute(request(0, List.of()));
        assertEquals("EMPTY", result.status());
        assertEquals(0, result.totalMinutes());
        assertEquals(List.of(), result.ratios());
    }

    @Test
    void disabledCloudFailsWith503() {
        ApiException error = assertThrows(ApiException.class,
                () -> client().compute(request(50, List.of(new SubjectMinutes(1, "数学", 50)))));
        assertEquals(503, error.status);
        assertEquals(CloudErrorCodes.CLOUD_UNAVAILABLE, error.code);
    }

    @Test
    void rejectsTotalMismatchWith400() {
        ApiException error = assertThrows(ApiException.class,
                () -> client().compute(request(50, List.of(new SubjectMinutes(1, "数学", 40)))));
        assertEquals(400, error.status);
    }

    @Test
    void rejectsNegativeMinutesWith400() {
        ApiException error = assertThrows(ApiException.class,
                () -> client().compute(request(-5, List.of(new SubjectMinutes(1, "数学", -5)))));
        assertEquals(400, error.status);
    }

    @Test
    void rejectsEmptyRequestId() {
        SubjectRatioRequest bad = new SubjectRatioRequest(" ", LocalDate.parse("2026-11-02"),
                LocalDate.parse("2026-11-08"), 10, List.of(new SubjectMinutes(1, "数学", 10)));
        ApiException error = assertThrows(ApiException.class, () -> client().compute(bad));
        assertEquals(400, error.status);
    }

}
