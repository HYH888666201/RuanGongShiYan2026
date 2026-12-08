package edu.studytime.focus;

import edu.studytime.common.ApiResponse;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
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

    FocusController(FocusService focus) { this.focus = focus; }

    @GetMapping("/tasks")
    ApiResponse<List<TaskView>> tasks(Principal principal) {
        return ApiResponse.ok(focus.tasks(user(principal)));
    }

    @PostMapping("/tasks")
    ApiResponse<TaskView> task(Principal principal, @RequestBody CreateTask input) {
        return ApiResponse.ok(focus.createTask(user(principal), input));
    }

    @GetMapping("/focus/active")
    ApiResponse<FocusView> active(Principal principal) {
        return ApiResponse.ok(focus.active(user(principal), false));
    }

    @PostMapping("/focus/recover")
    ApiResponse<FocusView> recover(Principal principal) {
        return ApiResponse.ok(focus.active(user(principal), true));
    }

    @PostMapping("/focus")
    ApiResponse<FocusView> start(Principal principal, HttpSession session, @RequestBody StartFocus input,
                                 @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok(focus.start(user(principal), input, key, session));
    }

    @PostMapping("/focus/{id}/pause")
    ApiResponse<FocusView> pause(Principal principal, @PathVariable long id, @RequestBody PauseFocus input) {
        return ApiResponse.ok(focus.pause(user(principal), id, input));
    }

    @PostMapping("/focus/{id}/resume")
    ApiResponse<FocusView> resume(Principal principal, @PathVariable long id,
                                  @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.resume(user(principal), id, version(input)));
    }

    @PostMapping("/focus/{id}/heartbeat")
    ApiResponse<FocusView> heartbeat(Principal principal, @PathVariable long id, @RequestBody ChangeFocus input) {
        return ApiResponse.ok(focus.heartbeat(user(principal), id, input.version()));
    }

    @PostMapping("/focus/{id}/finish")
    ApiResponse<FocusView> finish(Principal principal, @PathVariable long id,
                                  @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.finish(user(principal), id, version(input)));
    }

    @PostMapping("/focus/{id}/void")
    ApiResponse<FocusView> voidFocus(Principal principal, @PathVariable long id,
                                     @RequestBody(required = false) ChangeFocus input) {
        return ApiResponse.ok(focus.voidFocus(user(principal), id, version(input)));
    }

    @PostMapping("/focus/{id}/rating")
    ApiResponse<FocusView> rating(Principal principal, @PathVariable long id, @RequestBody RateFocus input,
                                  @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        return ApiResponse.ok(focus.rate(user(principal), id, input, key));
    }

    @GetMapping("/focus/records")
    ApiResponse<List<FocusView>> records(Principal principal) {
        return ApiResponse.ok(focus.records(user(principal)));
    }

    @PostMapping("/rest")
    ApiResponse<RestView> rest(Principal principal, HttpSession session) {
        return ApiResponse.ok(focus.rest(user(principal), session));
    }

    @GetMapping("/reminders")
    ApiResponse<List<ReminderView>> reminders(Principal principal) {
        return ApiResponse.ok(focus.reminders(user(principal)));
    }

    @PostMapping("/reminders/{date}/ack")
    ApiResponse<ReminderView> ack(Principal principal, @PathVariable LocalDate date) {
        return ApiResponse.ok(focus.acknowledge(user(principal), date));
    }

    private long user(Principal principal) {
        return focus.student(principal == null ? null : principal.getName());
    }

    private static Integer version(ChangeFocus input) {
        return input == null ? null : input.version();
    }
}
