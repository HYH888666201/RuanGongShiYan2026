package edu.studytime.account;
import java.text.Normalizer; import java.util.*;
import jakarta.validation.Valid; import jakarta.validation.constraints.*;
import net.sourceforge.pinyin4j.PinyinHelper;
import edu.studytime.common.*; import org.springframework.security.core.Authentication; import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/student/me")
public class AliasController {
 private final AccountMapper accounts;private final CurrentUser current;
 public AliasController(AccountMapper accounts,CurrentUser current){this.accounts=accounts;this.current=current;}
 public record AliasBody(@NotBlank @Size(min=2,max=20) String alias,@AssertTrue boolean confirmAnonymous){}
 @PutMapping("/alias") ApiResponse<?> alias(Authentication a,@Valid @RequestBody AliasBody body){
  var u=current.require(a);var alias=Normalizer.normalize(body.alias().strip(),Normalizer.Form.NFKC);
  if(!alias.matches("[\\p{IsHan}A-Za-z0-9_-]{2,20}")||alias.contains(u.displayName())||alias.matches(".*[0-9]{7,}.*"))throw new ApiException(400,"INVALID_ALIAS","化名仅含汉字、字母、数字、下划线或连字符，不得含本人姓名及身份号码");
  accounts.changeAlias(u.id(),alias,sortKey(alias));return ApiResponse.ok(Map.of("alias",alias));
 }
 static String sortKey(String alias){
  var s=new StringBuilder();for(char ch:alias.toCharArray()){var options=PinyinHelper.toHanyuPinyinStringArray(ch);s.append(options!=null?options[0].replaceAll("[0-9]",""):String.valueOf(ch).toLowerCase(Locale.ROOT));}
  return s.toString();
 }
}
