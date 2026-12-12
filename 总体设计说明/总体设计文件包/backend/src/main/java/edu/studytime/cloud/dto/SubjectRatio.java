package edu.studytime.cloud.dto;

/**
 * 云端返回的单科占比。
 *
 * <p>ratioPercent 为两位小数字符串（如 "66.67"），按需求 F05/F11 保留两位小数，
 * 各科合计可能因四舍五入与 100.00 相差 0.01，不在服务端暗中改数。</p>
 */
public record SubjectRatio(long subjectId, String subjectName, int minutes, String ratioPercent) {
}
