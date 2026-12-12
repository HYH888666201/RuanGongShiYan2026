package edu.studytime.cloud;

import edu.studytime.cloud.dto.SubjectMinutes;
import edu.studytime.cloud.dto.SubjectRatio;
import edu.studytime.cloud.dto.SubjectRatioRequest;
import edu.studytime.cloud.dto.SubjectRatioResult;
import edu.studytime.common.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 真实 FunctionGraph subject-ratio 调用实现。
 *
 * <p>约定（对应接口约定 V1.1 / 需求 I02）：</p>
 * <ul>
 *   <li>入参为服务端核算后的各科分钟与日期范围，不传口令与个人身份；</li>
 *   <li>超时：连接 3 s、整次 10 s；超时与 5xx 最多重试 2 次，4xx 不重试；</li>
 *   <li>返回必须带云平台 cloudRequestId；比例两位小数、0~100；</li>
 *   <li>失败抛 503 CLOUD_UNAVAILABLE，页面显示失败/重试，不伪造本地结果。</li>
 * </ul>
 */
@Service
public class FunctionGraphSubjectRatioClient  {

    private static final Logger log = LoggerFactory.getLogger(FunctionGraphSubjectRatioClient.class);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final CloudProperties properties;
    private final RestClient restClient;

    public FunctionGraphSubjectRatioClient(CloudProperties properties, RestClient cloudRestClient) {
        this.properties = properties;
        this.restClient = cloudRestClient;
    }

    public SubjectRatioResult compute(SubjectRatioRequest request) {
        validate(request);
        if (request.totalMinutes() == 0) {
            // 空范围不进入云端除零分支；页面按“无专注记录”展示，不属于云端失败。
            return new SubjectRatioResult(null, "EMPTY", request.from(), request.to(), 0, List.of());
        }
        if (!properties.isEnabled()) {
            throw new ApiException(503, CloudErrorCodes.CLOUD_UNAVAILABLE, "云端占比服务尚未启用，请稍后重试");
        }
        Target target = target();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", request.requestId());
        payload.put("from", request.from().toString());
        payload.put("to", request.to().toString());
        payload.put("totalMinutes", request.totalMinutes());
        List<Map<String, Object>> subjects = new ArrayList<>();
        for (SubjectMinutes subject : request.subjects()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("subjectId", subject.subjectId());
            item.put("subjectName", subject.subjectName());
            item.put("minutes", subject.minutes());
            subjects.add(item);
        }
        payload.put("subjects", subjects);

        int attempts = Math.min(2, Math.max(0, properties.getMaxRetries())) + 1;
        RuntimeException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                ResponseEntity<String> response = restClient.post()
                        .uri(target.uri())
                        .contentType(MediaType.APPLICATION_JSON)
                        .headers(headers -> {
                            if (target.direct()) {
                                headers.set("X-Auth-Token", properties.getAuthToken().trim());
                                headers.set("X-CFF-Request-Version", "v1");
                            } else if (properties.getServiceToken() != null && !properties.getServiceToken().isBlank()) {
                                headers.setBearerAuth(properties.getServiceToken());
                            }
                        })
                        .body(payload)
                        .retrieve()
                        .toEntity(String.class);
                return parse(unwrap(response,target.direct()), request);
            } catch (RestClientResponseException e) {
                int status=e.getStatusCode().value();
                if(target.direct() && (status==401 || status==403)) {
                    log.warn("FunctionGraph认证/授权失败（HTTP {}），请更新CLOUD_AUTH_TOKEN并检查调用权限",status);
                    throw new ApiException(503,"CLOUD_AUTH_REQUIRED","云端身份认证失效或无调用权限，请更新Token并重启后端");
                }
                if (e.getStatusCode().is4xxClientError()) {
                    log.warn("云函数拒绝占比请求：HTTP {}", status);
                    throw new ApiException(502, CloudErrorCodes.CLOUD_INVALID_RESPONSE, "云端拒绝了占比请求，请检查函数配置与请求数据");
                }
                last = e;
            } catch (RestClientException e) {
                last = e;
            }
            log.warn("云端占比调用失败（第 {} 次，共 {} 次）：{}", attempt, attempts, last == null ? "" : last.getClass().getSimpleName());
            if (attempt < attempts) {
                sleep(200L * attempt);
            }
        }
        throw new ApiException(503, CloudErrorCodes.CLOUD_UNAVAILABLE, "云端占比服务暂不可用，请稍后重试");
    }

    private record Target(URI uri, boolean direct) {}

    /** No APIG instance is needed for the authenticated native invoke endpoint. */
    private Target target() {
        String mode=properties.getInvokeMode();
        if("APIG".equalsIgnoreCase(mode)) {
            if(properties.getSubjectRatioUrl()==null || properties.getSubjectRatioUrl().isBlank())
                throw unavailable("云函数HTTP入口未配置");
            return new Target(URI.create(properties.getSubjectRatioUrl()),false);
        }
        if(!"FUNCTIONGRAPH".equalsIgnoreCase(mode)) throw unavailable("CLOUD_INVOKE_MODE只支持FUNCTIONGRAPH或APIG");
        String urn=properties.getFunctionUrn();
        var match=java.util.regex.Pattern.compile("urn:fss:([a-z0-9-]+):([a-fA-F0-9]{32}):function:([A-Za-z0-9_-]+):([A-Za-z0-9_-]+):([A-Za-z0-9_-]+)").matcher(urn==null?"":urn.trim());
        if(!match.matches()) throw unavailable("请配置有效的CLOUD_FUNCTION_URN");
        String token=properties.getAuthToken();
        if(token==null || token.isBlank()) throw new ApiException(503,"CLOUD_AUTH_REQUIRED","请先在本机获取项目级IAM Token并设置CLOUD_AUTH_TOKEN");
        if(token.contains("\r") || token.contains("\n")) throw unavailable("IAM Token格式不正确");
        String region=match.group(1), project=match.group(2);
        String officialHost="functiongraph."+region+".myhuaweicloud.com";
        String endpoint=properties.getFunctiongraphEndpoint();
        URI base=URI.create(endpoint==null||endpoint.isBlank()?"https://"+officialHost:endpoint);
        boolean loopback="127.0.0.1".equals(base.getHost()) || "localhost".equals(base.getHost());
        if(base.getRawQuery()!=null || base.getFragment()!=null || base.getUserInfo()!=null
            || (base.getRawPath()!=null && !base.getRawPath().isEmpty() && !"/".equals(base.getRawPath()))
            || !("https".equals(base.getScheme()) || (loopback && "http".equals(base.getScheme())))
            || (!loopback && !officialHost.equals(base.getHost())))
            throw unavailable("FunctionGraph endpoint必须是对应地域的官方HTTPS地址");
        String prefix=base.toString().replaceAll("/+$","");
        return new Target(URI.create(prefix+"/v2/"+project+"/fgs/functions/"+urn.trim()+"/invocations"),true);
    }

    @SuppressWarnings("unchecked")
    private Map<?,?> object(Object value) {
        if(value instanceof Map<?,?> map) return map;
        if(value instanceof String text) {
            try { return new ObjectMapper().readValue(text,Map.class); }
            catch(java.io.IOException ex) { throw invalidResponse("云端返回不是合法JSON对象"); }
        }
        throw invalidResponse("云端返回格式错误");
    }

    private Map<?,?> unwrap(ResponseEntity<String> response, boolean direct) {
        String err=response.getHeaders().getFirst("X-Func-Err-Code");
        String failed=response.getHeaders().getFirst("X-Is-Func-Err");
        if((err!=null && !"0".equals(err)) || "true".equalsIgnoreCase(failed) || "1".equals(failed))
            throw invalidResponse("云函数执行失败，请查看FunctionGraph日志");
        Map<?,?> body=object(response.getBody());
        if(!direct) return body;
        String platformId=response.getHeaders().getFirst("X-Cff-Request-Id");
        for(int depth=0;depth<4;depth++) {
            if ((body.get("errorMessage") != null && !body.get("errorMessage").toString().isBlank())
                || (body.get("error_code") != null && !body.get("error_code").toString().isBlank()
                    && !"0".equals(body.get("error_code").toString()))) {
                String detail = "code=" + body.get("error_code")
                    + ", type=" + body.get("errorType")
                    + ", message=" + body.get("error_msg")
                    + ", functionMessage=" + body.get("errorMessage");
                String token = properties.getAuthToken();
                if(token != null && !token.isBlank()) detail = detail.replace(token.trim(), "[REDACTED]");
                detail = detail.replaceAll("[\\r\\n\\t]", " ");
                if(detail.length() > 800) detail = detail.substring(0,800);
                throw invalidResponse(detail);
            }
            if(body.containsKey("result")) {
                if(asInt(body.get("status"),-1)!=200) throw invalidResponse("FunctionGraph同步执行未成功");
                Object id=body.get("request_id");
                if(id!=null && !id.toString().isBlank()) {
                    if(platformId!=null && !platformId.equals(id.toString())) throw invalidResponse("平台调用号不一致");
                    platformId=id.toString();
                }
                body=object(body.get("result"));continue;
            }
            if(body.containsKey("statusCode") && body.containsKey("body")) {
                if(asInt(body.get("statusCode"),-1)!=200) throw invalidResponse("云函数业务执行失败");
                Object nested=body.get("body");
                if(Boolean.TRUE.equals(body.get("isBase64Encoded"))) {
                    try { nested=new String(Base64.getDecoder().decode(String.valueOf(nested)),StandardCharsets.UTF_8); }
                    catch(IllegalArgumentException ex) { throw invalidResponse("云端Base64返回不合法"); }
                }
                body=object(nested);continue;
            }
            break;
        }
        if(platformId==null || platformId.isBlank() || !platformId.equals(body.get("cloudRequestId")))
            throw invalidResponse("缺少或不匹配真实平台调用号");
        return body;
    }

    private static ApiException unavailable(String message) {
        return new ApiException(503,CloudErrorCodes.CLOUD_UNAVAILABLE,message);
    }

    private void validate(SubjectRatioRequest request) {
        if (request == null) {
            throw badRequest("占比请求不能为空");
        }
        if (request.requestId() == null || request.requestId().isBlank()) {
            throw badRequest("requestId 不能为空");
        }
        if (request.from() == null || request.to() == null || request.from().isAfter(request.to())) {
            throw badRequest("日期范围不合法");
        }
        if (request.subjects() == null) {
            throw badRequest("科目列表不能为空");
        }
        int sum = 0;
        java.util.Set<Long> ids = new java.util.HashSet<>();
        if(request.totalMinutes()<0) throw badRequest("totalMinutes不能为负数");
        for (SubjectMinutes subject : request.subjects()) {
            if (subject == null || subject.subjectId() <= 0 || subject.subjectName() == null
                    || subject.subjectName().isBlank() || subject.minutes() < 0) {
                throw badRequest("科目数据不合法");
            }
            if(!ids.add(subject.subjectId())) throw badRequest("科目编号不能重复");
            try { sum = Math.addExact(sum,subject.minutes()); }
            catch(ArithmeticException ex) { throw badRequest("分钟合计超出范围"); }
        }
        if (sum != request.totalMinutes()) {
            throw badRequest("totalMinutes 与科目分钟合计不一致");
        }
    }

    private SubjectRatioResult parse(Map<?, ?> body, SubjectRatioRequest request) {
        if (body == null) {
            throw invalidResponse("云端返回为空");
        }
        Object statusValue = body.get("status");
        String status = statusValue == null ? null : statusValue.toString();
        if (!"OK".equals(status) && !"EMPTY".equals(status)) {
            throw invalidResponse("云端返回状态非法");
        }
        int totalMinutes = asInt(body.get("totalMinutes"), -1);
        if (totalMinutes != request.totalMinutes()) {
            throw invalidResponse("云端返回总分钟与请求不一致");
        }
        Object requestIdValue = body.get("cloudRequestId");
        String cloudRequestId = requestIdValue == null ? null : requestIdValue.toString();
        if (!request.from().toString().equals(body.get("from")) || !request.to().toString().equals(body.get("to"))) {
            throw invalidResponse("云端返回日期与请求不一致");
        }
        if ("EMPTY".equals(status) && totalMinutes != 0) throw invalidResponse("非空请求不能返回EMPTY");
        if ("EMPTY".equals(status)) {
            return new SubjectRatioResult(cloudRequestId, status, request.from(), request.to(), totalMinutes, List.of());
        }
        if (cloudRequestId == null || cloudRequestId.isBlank()) {
            throw invalidResponse("缺少 cloudRequestId");
        }
        Object ratiosValue = body.get("ratios");
        if (!(ratiosValue instanceof List<?> list) || list.size() != request.subjects().size()) {
            throw invalidResponse("云端返回科目数量不一致");
        }
        Map<Long, SubjectMinutes> byId = new LinkedHashMap<>();
        for (SubjectMinutes subject : request.subjects()) {
            byId.put(subject.subjectId(), subject);
        }
        List<SubjectRatio> ratios = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> ratio)) {
                throw invalidResponse("云端科目数据格式错误");
            }
            long subjectId = asLong(ratio.get("subjectId"), -1);
            if(!seen.add(subjectId)) throw invalidResponse("云端返回重复科目");
            SubjectMinutes source = byId.get(subjectId);
            if (source == null) {
                throw invalidResponse("云端返回了请求之外的科目");
            }
            int minutes = asInt(ratio.get("minutes"), -1);
            if (minutes != source.minutes()) {
                throw invalidResponse("云端返回科目分钟与请求不一致");
            }
            Object percentValue = ratio.get("ratioPercent");
            String percent = percentValue == null ? null : percentValue.toString();
            validatePercent(percent);
            BigDecimal expected=BigDecimal.valueOf(minutes).multiply(HUNDRED)
                .divide(BigDecimal.valueOf(request.totalMinutes()),2,java.math.RoundingMode.HALF_UP);
            if(expected.compareTo(new BigDecimal(percent))!=0) throw invalidResponse("云端占比与分钟不一致");
            ratios.add(new SubjectRatio(subjectId, source.subjectName(), minutes, percent));
        }
        return new SubjectRatioResult(cloudRequestId, status, request.from(), request.to(), totalMinutes, ratios);
    }

    private void validatePercent(String percent) {
        if (percent == null || !percent.matches("(?:0|[1-9][0-9]?|100)\\.[0-9]{2}")) {
            throw invalidResponse("缺少占比数值");
        }
        BigDecimal value;
        try {
            value = new BigDecimal(percent);
        } catch (NumberFormatException e) {
            throw invalidResponse("占比数值不是合法数字");
        }
        if (value.scale() > 2) {
            throw invalidResponse("占比超过两位小数");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0 || value.compareTo(HUNDRED) > 0) {
            throw invalidResponse("占比超出 0~100 范围");
        }
    }

    private static int asInt(Object value, int fallback) {
        if (!(value instanceof Number number)) return fallback;
        try { return new BigDecimal(number.toString()).intValueExact(); }
        catch (NumberFormatException | ArithmeticException ex) { return fallback; }
    }

    private static long asLong(Object value, long fallback) {
        if (value instanceof Number number) {
            try { return new BigDecimal(number.toString()).longValueExact(); }
            catch (NumberFormatException | ArithmeticException ex) { return fallback; }
        }
        if (value instanceof String text) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static ApiException badRequest(String message) {
        return new ApiException(400, "BAD_REQUEST", message);
    }

    private static ApiException invalidResponse(String message) {
        return new ApiException(502, CloudErrorCodes.CLOUD_INVALID_RESPONSE, message);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
