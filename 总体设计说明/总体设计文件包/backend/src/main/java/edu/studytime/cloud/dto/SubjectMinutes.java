package edu.studytime.cloud.dto;

/**
 * 单科有效分钟。分钟为「学生＋科目＋自然日累计原始毫秒后 floor」再按范围相加的整数，
 * 与需求 N05 / 业务规则 §2 的统一口径一致。
 */
public record SubjectMinutes(long subjectId, String subjectName, int minutes) {
}
