package edu.studytime.cloud;

/** D 模块稳定错误码（HTTP 状态由 ApiException 携带）。 */
public final class CloudErrorCodes {

    /** 云函数超时/不可达/重试后仍失败。HTTP 503。 */
    public static final String CLOUD_UNAVAILABLE = "CLOUD_UNAVAILABLE";

    /** 云端返回缺失必填字段、比例非法、科目不一致等。HTTP 502。 */
    public static final String CLOUD_INVALID_RESPONSE = "CLOUD_INVALID_RESPONSE";

    /** 内部接口签名缺失、错误或时间戳超出允许范围。HTTP 401。 */
    public static final String INVALID_SERVICE_SIGNATURE = "INVALID_SERVICE_SIGNATURE";

    /** 内部接口 nonce 重放。HTTP 401。 */
    public static final String REPLAY_DETECTED = "REPLAY_DETECTED";

    /** 同一 jobKey 正在执行。HTTP 409。 */
    public static final String JOB_IN_PROGRESS = "JOB_IN_PROGRESS";

    /** 同一 Idempotency-Key 对应不同内容。HTTP 409。 */
    public static final String IDEMPOTENCY_CONFLICT = "IDEMPOTENCY_CONFLICT";

    private CloudErrorCodes() {
    }
}
