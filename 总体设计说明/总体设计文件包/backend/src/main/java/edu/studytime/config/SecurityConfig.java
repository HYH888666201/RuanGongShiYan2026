package edu.studytime.config;
import edu.studytime.common.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
@Configuration
public class SecurityConfig {
 @Bean PasswordEncoder passwordEncoder(){ return new BCryptPasswordEncoder(); }
 @Bean HttpSessionSecurityContextRepository contextRepository(){ return new HttpSessionSecurityContextRepository(); }
 @Bean @Profile("!t05-local-preview") SecurityFilterChain chain(HttpSecurity http,ObjectMapper json) throws Exception {
  var csrfRepo=CookieCsrfTokenRepository.withHttpOnlyFalse();
  http.csrf(c -> c.csrfTokenRepository(csrfRepo).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
   .securityContext(c -> c.securityContextRepository(contextRepository()))
   .authorizeHttpRequests(a -> a
      .requestMatchers(HttpMethod.GET,"/api/v1/auth/csrf","/api/v1/health").permitAll()
      .requestMatchers(HttpMethod.POST,"/api/v1/auth/login").permitAll()
      .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
      .requestMatchers("/api/v1/teacher/**").hasRole("TEACHER")
      .requestMatchers("/api/v1/student/**").hasRole("STUDENT")
      .anyRequest().authenticated())
   .exceptionHandling(e -> e
      .authenticationEntryPoint((req,res,ex)->{res.setStatus(401);res.setContentType("application/json;charset=UTF-8");json.writeValue(res.getOutputStream(),ApiResponse.error("UNAUTHENTICATED","请先登录"));})
      .accessDeniedHandler((req,res,ex)->{res.setStatus(403);res.setContentType("application/json;charset=UTF-8");json.writeValue(res.getOutputStream(),ApiResponse.error("FORBIDDEN","无权限或请求校验失败"));}))
   .formLogin(c -> c.disable()).httpBasic(c -> c.disable()).logout(c -> c.disable());
  return http.build();
 }
}
