package edu.studytime.statistics;

import edu.studytime.account.CurrentUser;
import edu.studytime.common.ApiException;
import edu.studytime.common.ApiResponse;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class WeeklyForecastController {
    private final CurrentUser current;
    private final WeeklyForecastService forecasts;

    WeeklyForecastController(CurrentUser current, WeeklyForecastService forecasts) {
        this.current = current;
        this.forecasts = forecasts;
    }

    @GetMapping("/api/v1/student/weekly-forecast")
    ApiResponse<WeeklyForecastService.Forecast> personal(Authentication authentication) {
        var user = current.require(authentication);
        if (!"STUDENT".equals(user.role())) {
            throw new ApiException(403, "FORBIDDEN", "仅学生可查看本人周报");
        }
        return ApiResponse.ok(forecasts.personal(user.id()));
    }
}
