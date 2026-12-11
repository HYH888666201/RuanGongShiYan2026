package edu.studytime.cloud;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 云端（华为云 FunctionGraph）相关配置。
 *
 * <p>所有敏感配置只从环境变量注入，不写入仓库、前端或录屏。
 * 对应 docs/接口约定.md「云接口由 D 补齐正式 FunctionGraph 入参、认证、超时、重试和回调签名」。</p>
 */
@ConfigurationProperties(prefix = "studytime.cloud")
public class CloudProperties {

    /** 是否启用真实云端调用；未完成 T02 部署前保持 false，调用会返回 CLOUD_UNAVAILABLE。 */
    private boolean enabled = false;
    private String invokeMode = "FUNCTIONGRAPH";
    private String functionUrn = "";
    private String functiongraphEndpoint = "";
    private String authToken = "";
    public String getInvokeMode() { return invokeMode; }
    public void setInvokeMode(String value) { invokeMode=value; }
    public String getFunctionUrn() { return functionUrn; }
    public void setFunctionUrn(String value) { functionUrn=value; }
    public String getFunctiongraphEndpoint() { return functiongraphEndpoint; }
    public void setFunctiongraphEndpoint(String value) { functiongraphEndpoint=value; }
    public String getAuthToken() { return authToken; }
    public void setAuthToken(String value) { authToken=value; }

    private String internalServiceId = "badge-check";
    public String getInternalServiceId() { return internalServiceId; }
    public void setInternalServiceId(String value) { internalServiceId=value; }

    /** subject-ratio 函数的完整调用地址（FunctionGraph 触发器 URL 或 API 网关地址）。 */
    private String subjectRatioUrl = "";

    /** 调用云函数使用的服务令牌（由环境变量注入，禁止提交）。 */
    private String serviceToken = "";

    /** 连接超时（毫秒），文档约定 3 秒。 */
    private int connectTimeoutMs = 3000;

    /** 整次请求超时（毫秒），文档约定 10 秒。 */
    private int requestTimeoutMs = 10000;

    /** 最多重试次数，文档约定最多 2 次；每次使用同一 requestId。 */
    private int maxRetries = 2;

    /** 内部接口 HMAC 共享密钥，云函数与后台各自从环境变量读取。 */
    private String internalSharedSecret = "";

    /** 内部接口时间戳允许偏差（秒），文档约定 300 秒。 */
    private long clockSkewSeconds = 300;

    /** nonce 保留时长（分钟），文档约定至少 10 分钟。 */
    private int nonceRetentionMinutes = 10;

    /** 是否允许受控手动触发勋章检查（仅测试环境）。 */
    private boolean manualCheckEnabled = false;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getSubjectRatioUrl() {
        return subjectRatioUrl;
    }

    public void setSubjectRatioUrl(String subjectRatioUrl) {
        this.subjectRatioUrl = subjectRatioUrl;
    }

    public String getServiceToken() {
        return serviceToken;
    }

    public void setServiceToken(String serviceToken) {
        this.serviceToken = serviceToken;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    public void setRequestTimeoutMs(int requestTimeoutMs) {
        this.requestTimeoutMs = requestTimeoutMs;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public String getInternalSharedSecret() {
        return internalSharedSecret;
    }

    public void setInternalSharedSecret(String internalSharedSecret) {
        this.internalSharedSecret = internalSharedSecret;
    }

    public long getClockSkewSeconds() {
        return clockSkewSeconds;
    }

    public void setClockSkewSeconds(long clockSkewSeconds) {
        this.clockSkewSeconds = clockSkewSeconds;
    }

    public int getNonceRetentionMinutes() {
        return nonceRetentionMinutes;
    }

    public void setNonceRetentionMinutes(int nonceRetentionMinutes) {
        this.nonceRetentionMinutes = nonceRetentionMinutes;
    }

    public boolean isManualCheckEnabled() {
        return manualCheckEnabled;
    }

    public void setManualCheckEnabled(boolean manualCheckEnabled) {
        this.manualCheckEnabled = manualCheckEnabled;
    }
}
