package edu.studytime.account;
import edu.studytime.common.ApiException;
import org.springframework.security.core.Authentication; import org.springframework.stereotype.Component;
@Component
public class CurrentUser {
 private final AccountMapper accounts;
 public CurrentUser(AccountMapper accounts){this.accounts=accounts;}
 public AccountMapper.UserRow require(Authentication auth){
  if(auth==null || !auth.isAuthenticated())throw new ApiException(401,"UNAUTHENTICATED","请先登录");
  AccountMapper.UserRow row;
  try {row=accounts.byId(Long.parseLong(auth.getName()));}catch(NumberFormatException e){throw new ApiException(401,"UNAUTHENTICATED","登录状态无效");}
  if(row==null||!row.enabled())throw new ApiException(401,"UNAUTHENTICATED","账号不可用，请重新登录");
  return row;
 }
}
