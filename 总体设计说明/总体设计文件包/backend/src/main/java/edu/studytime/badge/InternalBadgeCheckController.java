package edu.studytime.badge;

import edu.studytime.common.ApiResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 云函数调用的内部受保护接口（I03）：/api/v1/internal/jobs/badge-check。
 *
 * <p>服务身份由 {@code InternalServiceAuthFilter} 校验（HMAC + 时间戳 + nonce），
 * 不读取浏览器会话；普通浏览器无法通过 CSRF/登录访问该路径。</p>
 */
@RestController
public class InternalBadgeCheckController {

    private final BadgeCheckService checkService;

    public InternalBadgeCheckController(BadgeCheckService checkService) {
        this.checkService = checkService;
    }

    @PostMapping("/api/v1/internal/jobs/badge-check")
    public ApiResponse<BadgeCheckSummary> check(@RequestBody BadgeCheckRequest request) {
        return ApiResponse.ok(checkService.check(request));
    }
}
