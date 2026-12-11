package edu.studytime.account;
import java.util.*; import jakarta.servlet.http.*; import jakarta.validation.Valid; import jakarta.validation.constraints.*;
import edu.studytime.common.*; import org.springframework.web.bind.annotation.*; import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken; import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder; import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository; import org.springframework.security.web.csrf.CsrfToken;
@RestController @RequestMapping("/api/v1/auth")
public class AuthController {
 private final AccountMapper accounts; private final CurrentUser current; private final PasswordEncoder encoder; private final HttpSessionSecurityContextRepository repository;
 public AuthController(AccountMapper accounts,CurrentUser current,PasswordEncoder encoder,HttpSessionSecurityContextRepository repository){this.accounts=accounts;this.current=current;this.encoder=encoder;this.repository=repository;}
 public record Login(@NotBlank @Size(max=64) String username,@NotBlank @Size(max=128) String password){}
 @GetMapping("/csrf") ApiResponse<?> csrf(CsrfToken token){return ApiResponse.ok(Map.of("token",token.getToken(),"headerName",token.getHeaderName()));}
 @PostMapping("/login") ApiResponse<?> login(@Valid @RequestBody Login body,HttpServletRequest req,HttpServletResponse res){
  var u=accounts.byUsername(body.username());
  if(u==null||!u.enabled()||!encoder.matches(body.password(),u.passwordHash()))throw new ApiException(401,"LOGIN_FAILED","账号或密码错误");
  req.getSession(true); req.changeSessionId();
  var auth=UsernamePasswordAuthenticationToken.authenticated(u.id().toString(),null,List.of(new SimpleGrantedAuthority("ROLE_"+u.role())));
  var ctx=SecurityContextHolder.createEmptyContext();ctx.setAuthentication(auth);SecurityContextHolder.setContext(ctx);repository.saveContext(ctx,req,res);
  return ApiResponse.ok(profile(u));
 }
 @GetMapping("/me") ApiResponse<?> me(Authentication a){return ApiResponse.ok(profile(current.require(a)));}
 @PostMapping("/logout") ApiResponse<?> logout(HttpServletRequest req){var session=req.getSession(false);if(session!=null)session.invalidate();SecurityContextHolder.clearContext();return ApiResponse.ok(null);}
 private Map<String,Object> profile(AccountMapper.UserRow u){
  var m=new LinkedHashMap<String,Object>();m.put("id",u.id());m.put("username",u.username());m.put("role",u.role());m.put("displayName",u.displayName());m.put("alias",u.alias());
  var focus="STUDENT".equals(u.role())?accounts.activeFocus(u.id()):null;
  m.put("activeFocus",focus);m.put("nextAction",focus!=null&&"WAIT_RATING".equals(focus.status())?"COMPLETE_RATING":"HOME");return m;
 }
}
