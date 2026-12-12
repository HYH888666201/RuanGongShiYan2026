package edu.studytime.badge;

import java.time.Instant;
import java.time.LocalDate;

/** 检查处理摘要（DF06），同时作为 cloud_job_run 的 summary_json 保存。 */
public record BadgeCheckSummary(
        String jobKey,
        String status,
        LocalDate checkedFrom,
        LocalDate checkedThrough,
        int usersScanned,
        int awardsCreated,
        int awardsSkipped,
        Instant startedAt,
        Instant finishedAt,
        String diagnostic) {
}
