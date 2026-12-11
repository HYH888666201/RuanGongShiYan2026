package edu.studytime.statistics;

import edu.studytime.account.CurrentUser;
import edu.studytime.common.ApiException;
import edu.studytime.common.ApiResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class StatisticsController {
    private final CurrentUser current;
    private final StatisticsService service;

    StatisticsController(CurrentUser current, StatisticsService service) {
        this.current = current;
        this.service = service;
    }

    @GetMapping("/student/statistics")
    ApiResponse<StatisticsService.PersonalStatistics> student(Authentication authentication,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        return ApiResponse.ok(service.personal(userId(authentication, "STUDENT"), from, to));
    }

    @GetMapping("/teacher/classes/{id}/statistics")
    ApiResponse<StatisticsService.ClassStatistics> teacher(Authentication authentication, @PathVariable("id") long classId,
            @RequestParam(name = "from", required = false) String from,
            @RequestParam(name = "to", required = false) String to) {
        long teacher = userId(authentication, "TEACHER");
        if (classId <= 0) {
            throw new ApiException(400, "BAD_REQUEST", "班级编号必须为正整数");
        }
        return ApiResponse.ok(service.classroom(teacher, classId, from, to));
    }

    private long userId(Authentication authentication, String role) {
        var user = current.require(authentication);
        if (!role.equals(user.role())) {
            throw new ApiException(403, "FORBIDDEN", "没有访问此统计的权限");
        }
        return user.id();
    }
}
