package edu.studytime.cloud;

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.studytime.common.ApiException;
import edu.studytime.common.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 仅拦截 /api/v1/internal/**：校验服务签名后把可重复读取的请求体交给下游。
 *
 * <p>该过滤器只挂在内部安全链上（见 {@link InternalSecurityConfig}），
 * 不会自动注册到 Servlet 容器，避免与浏览器安全链重复执行。</p>
 */
public class InternalServiceAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalServiceAuthFilter.class);
    private static final String INTERNAL_PREFIX = "/api/v1/internal/";

    private final InternalSignatureVerifier verifier;
    private final ObjectMapper objectMapper;

    public InternalServiceAuthFilter(InternalSignatureVerifier verifier, ObjectMapper objectMapper) {
        this.verifier = verifier;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith(INTERNAL_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] body = request.getInputStream().readAllBytes();
        try {
            verifier.verify(request, body);
        } catch (ApiException e) {
            writeError(response, e);
            return;
        } catch (RuntimeException e) {
            log.error("内部接口鉴权异常", e);
            writeError(response, new ApiException(500, "INTERNAL_ERROR", "内部接口处理失败"));
            return;
        }
        chain.doFilter(new RepeatableBodyRequest(request, body), response);
    }

    private void writeError(HttpServletResponse response, ApiException exception) throws IOException {
        // 安全链先于公共 RequestIdFilter 执行，这里补一个 requestId，保证错误体与普通接口一致。
        String existing = org.slf4j.MDC.get("requestId");
        boolean generated = existing == null;
        if (generated) {
            org.slf4j.MDC.put("requestId", java.util.UUID.randomUUID().toString());
        }
        try {
            response.setStatus(exception.status);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getOutputStream(), ApiResponse.error(exception.code, exception.getMessage()));
        } finally {
            if (generated) {
                org.slf4j.MDC.remove("requestId");
            }
        }
    }

    /** 缓存请求体，保证下游 @RequestBody 仍能读到完整内容。 */
    private static final class RepeatableBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private RepeatableBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body == null ? new byte[0] : body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return input.read(buffer, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("不支持异步读取");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
