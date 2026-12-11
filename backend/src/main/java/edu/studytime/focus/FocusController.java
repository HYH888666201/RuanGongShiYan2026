package edu.studytime.focus;

import edu.studytime.account.CurrentUser;
import edu.studytime.common.ApiException;
import edu.studytime.common.ApiResponse;
import java.time.LocalDate;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/student")
class FocusController {
    private final FocusService focus;
    private final CurrentUser current;

    FocusController(FocusService focus, CurrentUser current) {
        this.focus = focus;
        this.current = current;
    }

    @GetMapping("/tasks")
    ApiResponse<List<TaskView>> tasks(Authentication authentication) {
        return ApiResponse.ok(focus.tasks(studentId(authentication)));
    }

    @PostMapping("/tasks")
    ApiResponse<TaskView> task(Authentication authentication, @RequestBody CreateTask input) {
        return ApiResponse.ok(focus.createTask(studentId(authentication), input));
    }

    @GetMapping("/focus/active")
    ApiResponse<FocusView> active(Authentication authentication) {
        return ApiResponse.ok(focus.active(studentId(authentication), false));
    }

    @PostMapping("/focus/recover")
    ApiResponse<FocusView> recover(Authentication authentication) {
        return ApiResponse.ok(focus.active(studentId(authentication), true));
    }

    @PostMapping("/focus")
    ApiResponse<FocusView> start(Authentication authentication, @RequestBody StartFocus input,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok(focus.start(studentId(authentication), input, key));
    }

    @PostMapping("/focus/{id}/pause")
    ApiResponse<FocusView> pause(Authentication authentication, @PathVariable long id, @RequestBody PauseFocus input) {
        return ApiResponse.ok(focus.pause(studentId(authentication), id, input));
    }

    @PostMapping("/focus/{id}/resume")
    ApiResponse<FocusView> resume(Authentication authentication, @PathVariable long id,
                                  @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.resume(studentId(authentication), id, version(input)));
    }

    @PostMapping("/focus/{id}/heartbeat")
    ApiResponse<FocusView> heartbeat(Authentication authentication, @PathVariable long id, @RequestBody ChangeFocus input) {
        return ApiResponse.ok(focus.heartbeat(studentId(authentication), id, input.version()));
    }

    @PostMapping("/focus/{id}/finish")
    ApiResponse<FocusView> finish(Authentication authentication, @PathVariable long id,
                                  @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.finish(studentId(authentication), id, version(input)));
    }

    @PostMapping("/focus/{id}/void")
    ApiResponse<FocusView> voidFocus(Authentication authentication, @PathVariable long id,
                                     @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.voidFocus(studentId(authentication), id, version(input)));
    }

    @PostMapping("/focus/{id}/rating")
    ApiResponse<FocusView> rating(Authentication authentication, @PathVariable long id, @RequestBody RateFocus input,
                                  @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok(focus.rate(studentId(authentication), id, input, key));
    }

    @GetMapping("/focus/records")
    ApiResponse<List<FocusView>> records(Authentication authentication) {
        return ApiResponse.ok(focus.records(studentId(authentication)));
    }

    @PostMapping("/rest")
    ApiResponse<RestView> startRest(Authentication authentication) {
        return ApiResponse.ok(focus.startRest(studentId(authentication)));
    }

    @GetMapping("/rest")
    ApiResponse<RestView> activeRest(Authentication authentication) {
        return ApiResponse.ok(focus.activeRest(studentId(authentication)));
    }

    @GetMapping("/reminders")
    ApiResponse<List<ReminderView>> reminders(Authentication authentication) {
        return ApiResponse.ok(focus.reminders(studentId(authentication)));
    }

    @PostMapping("/reminders/{date}/ack")
    ApiResponse<ReminderView> ack(Authentication authentication, @PathVariable LocalDate date) {
        return ApiResponse.ok(focus.acknowledge(studentId(authentication), date));
    }

    private long studentId(Authentication authentication) {
        var account = current.require(authentication);
        if (!"STUDENT".equals(account.role())) {
            throw new ApiException(403, "FORBIDDEN", "仅学生账号可使用任务与专注。");
        }
        return account.id();
    }

    private static Integer version(ChangeFocus input) {
        return input == null ? null : input.version();
    }
}
