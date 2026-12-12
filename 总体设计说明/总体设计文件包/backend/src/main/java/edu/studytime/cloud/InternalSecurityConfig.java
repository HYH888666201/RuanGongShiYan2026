package edu.studytime.cloud;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * 内部服务安全链（只覆盖 /api/v1/internal/**）。
 *
 * <p>该链不读取浏览器会话、不校验 CSRF，只由 {@link InternalServiceAuthFilter} 校验 HMAC 服务身份。
 * 浏览器请求仍走 A 维护的公共安全链，写操作继续校验 CSRF。</p>
 *
 * <p>合并注意：A 的 SecurityConfig 合并时，保证本链 {@code @Order(1)} 排在最前，
 * 浏览器链对 /api/** 生效即可；不要把内部路径误放进浏览器链。</p>
 */
@Configuration
@org.springframework.context.annotation.Profile("!t05-local-preview")
public class InternalSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain internalServiceChain(HttpSecurity http,
                                                    InternalSignatureVerifier verifier,
                                                    ObjectMapper objectMapper) throws Exception {
        InternalServiceAuthFilter filter = new InternalServiceAuthFilter(verifier, objectMapper);
        http.securityMatcher("/api/v1/internal/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(registry -> registry.anyRequest().permitAll())
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterBefore(filter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
