package edu.studytime.badge;

import edu.studytime.account.CurrentUser;
import edu.studytime.common.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserResolver {
    private final CurrentUser current;
    public CurrentUserResolver(CurrentUser current) { this.current=current; }
    public long requireUserId(Authentication authentication) {
        var user=current.require(authentication);
        if (!"STUDENT".equals(user.role())) throw new ApiException(403,"FORBIDDEN","仅学生可查询本人勋章");
        return user.id();
    }
    public long requireAdmin(Authentication authentication) {
        var user=current.require(authentication);
        if (!"ADMIN".equals(user.role())) throw new ApiException(403,"FORBIDDEN","仅管理员可执行该操作");
        return user.id();
    }
}
