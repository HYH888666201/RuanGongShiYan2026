package edu.studytime;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
@SpringBootApplication(exclude=org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class)
public class StudytimeApplication {
  public static void main(String[] args) { SpringApplication.run(StudytimeApplication.class, args); }
}
