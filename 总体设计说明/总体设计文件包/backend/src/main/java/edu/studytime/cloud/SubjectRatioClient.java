package edu.studytime.cloud;

import java.time.LocalDate;
import java.util.List;

/** 接入 D 的服务端占比调用时，由实现方注册 Spring Bean。 */
public interface SubjectRatioClient {
    record SubjectMinutes(long subjectId, long minutes) {}
    record SubjectRatio(long subjectId, String ratioPercent) {}
    record SubjectRatioRequest(LocalDate from, LocalDate to, List<SubjectMinutes> subjects) {}
    record SubjectRatioResult(long totalMinutes, List<SubjectRatio> subjects, String requestId) {}

    SubjectRatioResult compute(SubjectRatioRequest request);
}
