package edu.studytime.cloud;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import edu.studytime.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpServletRequest;

class InternalSignatureVerifierTest {

    private static final byte[] BODY = "{\"jobKey\":\"badge-check:2026-12-08\"}"
            .getBytes(StandardCharsets.UTF_8);

    private InternalSignatureVerifier verifier(NonceMapper nonceMapper) {
        CloudProperties properties = new CloudProperties();
        properties.setInternalSharedSecret("test-secret");
        properties.setClockSkewSeconds(300);
        properties.setNonceRetentionMinutes(10);
        return new InternalSignatureVerifier(properties, nonceMapper);
    }

    private MockHttpServletRequest signedRequest(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/api/v1/internal/jobs/badge-check");
        long timestamp = Instant.now().getEpochSecond();
        String nonce = "nonce-1";
        String signature = verifier(null).sign("test-secret", "POST",
                "/api/v1/internal/jobs/badge-check", timestamp, nonce, BODY);
        request.addHeader(InternalSignatureVerifier.HEADER_SERVICE, "badge-check");
        request.addHeader(InternalSignatureVerifier.HEADER_TIMESTAMP, String.valueOf(timestamp));
        request.addHeader(InternalSignatureVerifier.HEADER_NONCE, nonce);
        request.addHeader(InternalSignatureVerifier.HEADER_SIGNATURE, signature);
        return request;
    }

    @Test
    void acceptsValidSignature() {
        NonceMapper nonceMapper = mock(NonceMapper.class);
        when(nonceMapper.insert(anyString(), anyString(), any())).thenReturn(1);
        MockHttpServletRequest request = signedRequest("");
        assertDoesNotThrow(() -> verifier(nonceMapper).verify(request, BODY));
    }

    @Test
    void rejectsTamperedBody() {
        NonceMapper nonceMapper = mock(NonceMapper.class);
        MockHttpServletRequest request = signedRequest("");
        ApiException error = assertThrows(ApiException.class,
                () -> verifier(nonceMapper).verify(request, "{\"jobKey\":\"x\"}".getBytes(StandardCharsets.UTF_8)));
        assertEquals(401, error.status);
        assertEquals(CloudErrorCodes.INVALID_SERVICE_SIGNATURE, error.code);
    }

    @Test
    void rejectsSkewedTimestamp() {
        NonceMapper nonceMapper = mock(NonceMapper.class);
        MockHttpServletRequest request = signedRequest("");
        request.removeHeader(InternalSignatureVerifier.HEADER_TIMESTAMP);
        request.addHeader(InternalSignatureVerifier.HEADER_TIMESTAMP,
                String.valueOf(Instant.now().getEpochSecond() - 1000));
        ApiException error = assertThrows(ApiException.class,
                () -> verifier(nonceMapper).verify(request, BODY));
        assertEquals(CloudErrorCodes.INVALID_SERVICE_SIGNATURE, error.code);
    }

    @Test
    void detectsReplay() {
        NonceMapper nonceMapper = mock(NonceMapper.class);
        when(nonceMapper.insert(anyString(), anyString(), any()))
                .thenThrow(new DuplicateKeyException("dup"));
        MockHttpServletRequest request = signedRequest("");
        ApiException error = assertThrows(ApiException.class,
                () -> verifier(nonceMapper).verify(request, BODY));
        assertEquals(401, error.status);
        assertEquals(CloudErrorCodes.REPLAY_DETECTED, error.code);
    }

    @Test
    void signIsStableForSameInput() {
        String first = verifier(null).sign("test-secret", "POST", "/api/v1/internal/jobs/badge-check",
                1700000000L, "n", BODY);
        String second = verifier(null).sign("test-secret", "POST", "/api/v1/internal/jobs/badge-check",
                1700000000L, "n", BODY);
        assertEquals(first, second);
        assertEquals(64, first.length());
    }

    /** 与 functions/badge-check/handler.py 的 _sign 同一算法、同一期望值，保证跨语言一致。 */
    @Test
    void matchesPythonCloudFunctionSample() {
        byte[] body = "{\"checkDate\":\"2026-12-08\",\"mode\":\"MANUAL\"}"
                .getBytes(StandardCharsets.UTF_8);
        String signature = verifier(null).sign("test-secret", "POST",
                "/api/v1/internal/jobs/badge-check", 1700000000L, "nonce-1", body);
        assertEquals("93519dd4635db9b49a5626ca73c1930dcbe4abeeffe2c5d68dce28aa622669ba", signature);
    }
    @Test
    void cannotReplayByChangingServiceIdentity() {
        NonceMapper mapper=mock(NonceMapper.class);
        var request=signedRequest("");
        request.removeHeader(InternalSignatureVerifier.HEADER_SERVICE);
        request.addHeader(InternalSignatureVerifier.HEADER_SERVICE,"other-service");
        assertThrows(ApiException.class,()->verifier(mapper).verify(request,BODY));
        org.mockito.Mockito.verifyNoInteractions(mapper);
    }
}
