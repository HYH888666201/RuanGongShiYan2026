package edu.studytime.badge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.studytime.badge.domain.BadgeRows.RuleVersionInsert;
import edu.studytime.badge.domain.IdempotencyRow;
import edu.studytime.badge.dto.CreateRuleRequest;
import edu.studytime.badge.dto.RuleVersionView;
import edu.studytime.cloud.CloudErrorCodes;
import edu.studytime.common.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 管理员新增规则版本（F13）：只 INSERT，不覆盖历史版本；可选 Idempotency-Key。
 *
 * <p>新版本从下一轮连续学习开始生效，当前轮继续绑定原版本。</p>
 */
@Service
public class BadgeAdminService {

    private static final String IDEMPOTENCY_OPERATION = "BADGE_RULE_CREATE";

    private final BadgeMapper mapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public BadgeAdminService(BadgeMapper mapper, ObjectMapper objectMapper, org.springframework.beans.factory.ObjectProvider<Clock> clocks) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.clock = clocks.getIfAvailable(() -> Clock.system(BadgeConfig.BUSINESS_ZONE)).withZone(BadgeConfig.BUSINESS_ZONE);
    }

    @Transactional
    public RuleVersionView create(long adminId, CreateRuleRequest request, String idempotencyKey) {
        validate(request);
        String key = idempotencyKey == null ? null : idempotencyKey.trim();
        String requestHash = sha256Hex(toJson(request));
        if (key != null && !key.isEmpty()) {
            if (key.length() > 64) {
                throw new ApiException(400, "BAD_REQUEST", "Idempotency-Key 过长");
            }
            IdempotencyRow existing = mapper.selectIdempotency(adminId, IDEMPOTENCY_OPERATION, key);
            if (existing != null) {
                if (!requestHash.equals(existing.requestHash())) {
                    throw new ApiException(409, CloudErrorCodes.IDEMPOTENCY_CONFLICT,
                            "同一 Idempotency-Key 对应不同请求内容");
                }
                return fromJson(existing.responseJson(), RuleVersionView.class);
            }
        }

        Instant createdAt = Instant.now(clock);
        RuleVersionInsert insert = new RuleVersionInsert();
        insert.setConsecutiveDays(request.consecutiveDays());
        insert.setName(request.name().trim());
        insert.setDescription(request.description().trim());
        insert.setCreatedBy(adminId);
        insert.setCreatedAt(createdAt);
        mapper.insertRule(insert);

        RuleVersionView view = new RuleVersionView(insert.getId(), request.consecutiveDays(),
                insert.getName(), insert.getDescription(), adminId, createdAt);
        if (key != null && !key.isEmpty()) {
            mapper.insertIdempotency(adminId, IDEMPOTENCY_OPERATION, key, requestHash, toJson(view), createdAt);
        }
        return view;
    }

    private void validate(CreateRuleRequest request) {
        if (request == null || request.consecutiveDays() == null) {
            throw new ApiException(400, "BAD_REQUEST", "请填写连续天数、名称和说明");
        }
        if (request.consecutiveDays() < 1) {
            throw new ApiException(400, "BAD_REQUEST", "连续天数必须大于 0");
        }
        if (request.name() == null || request.name().isBlank() || request.name().trim().length() > 60) {
            throw new ApiException(400, "BAD_REQUEST", "名称不能为空且最多 60 字");
        }
        if (request.description() == null || request.description().isBlank()
                || request.description().trim().length() > 255) {
            throw new ApiException(400, "BAD_REQUEST", "说明不能为空且最多 255 字");
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new ApiException(500, "INTERNAL_ERROR", "请求序列化失败");
        }
    }

    private <T> T fromJson(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new ApiException(500, "INTERNAL_ERROR", "幂等记录无法解析");
        }
    }

    private static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
