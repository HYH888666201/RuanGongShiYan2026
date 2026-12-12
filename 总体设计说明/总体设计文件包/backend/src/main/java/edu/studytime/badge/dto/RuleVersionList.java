package edu.studytime.badge.dto;

import java.util.List;

/** GET /api/v1/admin/badge-rules 的数据体：版本列表（最新在前）。 */
public record RuleVersionList(List<RuleVersionView> items) {
}
