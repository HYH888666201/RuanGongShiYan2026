package edu.studytime.cloud.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 真实云端占比结果。
 *
 * <p>cloudRequestId 是云平台返回的调用号/请求号，必须原样保留，
 * 用于向页面证明「这是真实云端结果」；不得用本地计算结果替代。</p>
 */
public record SubjectRatioResult(
        String cloudRequestId,
        String status,
        LocalDate from,
        LocalDate to,
        int totalMinutes,
        List<SubjectRatio> ratios) {
}
