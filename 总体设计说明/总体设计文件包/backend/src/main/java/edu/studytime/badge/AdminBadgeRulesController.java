package edu.studytime.badge;

import edu.studytime.badge.dto.CreateRuleRequest;
import edu.studytime.badge.dto.RuleVersionList;
import edu.studytime.badge.dto.RuleVersionView;
import edu.studytime.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 勋章规则版本维护（仅 ADMIN）：只新增版本，不覆盖历史。 */
@RestController
@RequestMapping("/api/v1/admin/badge-rules")
public class AdminBadgeRulesController {

    private final BadgeQueryService queryService;
    private final BadgeAdminService adminService;
    private final CurrentUserResolver currentUserResolver;

    public AdminBadgeRulesController(BadgeQueryService queryService, BadgeAdminService adminService,
                                     CurrentUserResolver currentUserResolver) {
        this.queryService = queryService;
        this.adminService = adminService;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping
    public ApiResponse<RuleVersionList> list(Authentication authentication) {
        currentUserResolver.requireAdmin(authentication);
        return ApiResponse.ok(new RuleVersionList(queryService.listRules()));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RuleVersionView>> create(
            Authentication authentication,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateRuleRequest request) {
        long adminId = currentUserResolver.requireAdmin(authentication);
        RuleVersionView view = adminService.create(adminId, request, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(view));
    }
}
