package edu.studytime.badge.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/v1/admin/badge-rules 请求体：管理员新增规则版本（旧版本不可覆盖）。 */
public record CreateRuleRequest(
        @NotNull(message = "连续天数不能为空")
        @Min(value = 1, message = "连续天数必须大于 0")
        Integer consecutiveDays,

        @NotBlank(message = "名称不能为空")
        @Size(max = 60, message = "名称最多 60 字")
        String name,

        @NotBlank(message = "说明不能为空")
        @Size(max = 255, message = "说明最多 255 字")
        String description) {
}
