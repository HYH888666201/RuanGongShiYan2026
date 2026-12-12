package edu.studytime.badge;

import edu.studytime.badge.dto.StudentBadgesResponse;
import edu.studytime.common.ApiResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 学生本人勋章与规则快照（GET /api/v1/student/badges）。 */
@RestController
public class StudentBadgesController {

    private final BadgeQueryService queryService;
    private final CurrentUserResolver currentUserResolver;

    public StudentBadgesController(BadgeQueryService queryService, CurrentUserResolver currentUserResolver) {
        this.queryService = queryService;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping("/api/v1/student/badges")
    public ApiResponse<StudentBadgesResponse> badges(Authentication authentication) {
        long userId = currentUserResolver.requireUserId(authentication);
        return ApiResponse.ok(queryService.getStudentBadges(userId));
    }
}
