package edu.studytime.cloud;

import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Keep C's existing API; only adapt metadata and the native D response. */
@Service
@ConditionalOnProperty(prefix="studytime.cloud",name="enabled",havingValue="true")
public class SubjectRatioBridge implements SubjectRatioClient {
    private final FunctionGraphSubjectRatioClient client;
    private final JdbcTemplate db;
    public SubjectRatioBridge(FunctionGraphSubjectRatioClient client, JdbcTemplate db) {
        this.client=client; this.db=db;
    }
    @Override public SubjectRatioResult compute(SubjectRatioRequest request) {
        List<edu.studytime.cloud.dto.SubjectMinutes> rows=request.subjects().stream().map(s -> {
            String name=db.queryForObject("SELECT name FROM subject WHERE id=?",String.class,s.subjectId());
            return new edu.studytime.cloud.dto.SubjectMinutes(s.subjectId(),name,Math.toIntExact(s.minutes()));
        }).toList();
        int total=rows.stream().mapToInt(edu.studytime.cloud.dto.SubjectMinutes::minutes)
            .reduce(0,Math::addExact);
        var result=client.compute(new edu.studytime.cloud.dto.SubjectRatioRequest(
            UUID.randomUUID().toString(),request.from(),request.to(),total,rows));
        return new SubjectRatioResult(result.totalMinutes(),result.ratios().stream()
            .map(s -> new SubjectRatio(s.subjectId(),s.ratioPercent())).toList(),result.cloudRequestId());
    }
}
