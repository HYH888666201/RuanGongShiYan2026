package edu.studytime.badge.domain;

import java.time.Instant;

/** 云任务执行记录（cloud_job_run）。有记录不等于业务成功，状态以 RUNNING/SUCCEEDED/FAILED 为准。 */
public record JobRow(String jobKey, String jobType, String status, Instant startedAt,
                     Instant finishedAt, String diagnostic, String summaryJson) {
}
