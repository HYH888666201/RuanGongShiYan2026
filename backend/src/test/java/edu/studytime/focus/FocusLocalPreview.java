package edu.studytime.focus;

import edu.studytime.StudytimeApplication;
import edu.studytime.common.ApiResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

public final class FocusLocalPreview {
    private static final String STUDENT_ID = "1001";
    private static final String PROFILE = "t05-local-preview";

    private FocusLocalPreview() {}

    public static void main(String[] args) {
        String databaseUrl = required("B_PREVIEW_DB_URL");
        if (!databaseUrl.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/studytime_t05_preview")) {
            throw new IllegalArgumentException("B_PREVIEW_DB_URL 必须指向本机的 studytime_t05_preview 测试库。");
        }
        String databaseUser = required("B_PREVIEW_DB_USER");
        String databasePassword = required("B_PREVIEW_DB_PASSWORD");
        Path frontend = Path.of("../frontend/dist").toAbsolutePath().normalize();
        if (!Files.isRegularFile(frontend.resolve("focus.html"))) {
            throw new IllegalStateException("请先构建前端，并从 backend 目录启动 studytime 本地预览。");
        }

        new SpringApplicationBuilder(StudytimeApplication.class, PreviewConfiguration.class)
                .profiles(PROFILE)
                .initializers(context -> TestPropertyValues.of(
                        "spring.datasource.url=" + databaseUrl + "?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8",
                        "spring.datasource.username=" + databaseUser,
                        "spring.datasource.password=" + databasePassword
                ).applyTo(context))
                .run("--server.address=127.0.0.1", "--server.port=8086",
                        "--spring.web.resources.static-locations=" + frontend.toUri());
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("缺少测试运行环境变量 " + name);
        }
        return value;
    }

    @TestConfiguration(proxyBeanMethods = false)
    @Profile(PROFILE)
    static class PreviewConfiguration {
        @Bean
        SecurityFilterChain previewSecurity(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(requests -> requests
                            .requestMatchers("/", "/focus.html", "/assets/**", "/error").permitAll()
                            .requestMatchers("/api/v1/auth/me", "/api/v1/auth/csrf", "/api/v1/subjects",
                                    "/api/v1/student/**").hasRole("STUDENT")
                            .anyRequest().denyAll())
                    .addFilterBefore(new PreviewStudentFilter(), AnonymousAuthenticationFilter.class)
                    .build();
        }

        @Bean
        RouterFunction<ServerResponse> previewRoutes(JdbcTemplate database) {
            return RouterFunctions.route()
                    .GET("/api/v1/auth/me", request -> ServerResponse.ok()
                            .body(ApiResponse.ok(new PreviewAccount("STUDENT", "studytime 测试学生"))))
                    .GET("/api/v1/auth/csrf", request -> {
                        CsrfToken token = (CsrfToken) request.servletRequest()
                                .getAttribute(CsrfToken.class.getName());
                        return ServerResponse.ok().body(ApiResponse.ok(
                                new PreviewCsrf(token.getToken(), token.getHeaderName())));
                    })
                    .GET("/api/v1/subjects", request -> ServerResponse.ok().body(ApiResponse.ok(
                            database.query("SELECT id, name FROM subject WHERE enabled ORDER BY id",
                                    (row, index) -> new PreviewSubject(row.getLong("id"), row.getString("name"))))))
                    .build();
        }
    }

    private static final class PreviewStudentFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            if (!"127.0.0.1".equals(request.getRemoteAddr()) || !"127.0.0.1".equals(request.getServerName())) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            SecurityContextHolder.getContext().setAuthentication(
                    new TestingAuthenticationToken(STUDENT_ID, null, "ROLE_STUDENT"));
            chain.doFilter(request, response);
        }
    }

    private record PreviewAccount(String role, String displayName) {}

    private record PreviewCsrf(String token, String headerName) {}

    private record PreviewSubject(long id, String name) {}
}
