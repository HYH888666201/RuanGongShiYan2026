package edu.studytime.cloud.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * C 模块授权汇总后交给 D 的占比请求（I02）。
 *
 * <p>C 负责按统一口径统计各科分钟，D 只负责送云端并校验结果，不按 userId 再查业务数据。
 * from/to 为业务日期闭区间（Asia/Shanghai）。</p>
 */
public record SubjectRatioRequest(
        String requestId,
        LocalDate from,
        LocalDate to,
        int totalMinutes,
        List<SubjectMinutes> subjects) {
}
