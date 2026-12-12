package edu.studytime.focus;

import static org.assertj.core.api.Assertions.assertThat;
import edu.studytime.StudytimeApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(classes={StudytimeApplication.class,FocusLocalPreview.PreviewConfiguration.class})
@ActiveProfiles({"test","t05-local-preview"})
class PreviewSecurityTest {
 @Autowired ApplicationContext context;
 @Test void previewUsesExactlyOneSecurityChainAndRetainsSharedBeans(){
  assertThat(context.getBeansOfType(SecurityFilterChain.class)).hasSize(1).containsKey("previewSecurity");
  assertThat(context.getBean(PasswordEncoder.class)).isNotNull();
 }
}
