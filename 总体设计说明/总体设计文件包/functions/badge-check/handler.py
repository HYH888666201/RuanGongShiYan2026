# -*- coding: utf-8 -*-
"""FunctionGraph 函数：badge-check（I03 每日勋章检查 / 受控手动演示）

触发方式：
1. 定时触发器：每天北京时间 12:00（UTC 04:00），event 为平台的 TIMER 事件；
2. 受控手动：event={"checkDate":"2026-12-08","mode":"MANUAL"}（仅测试环境开放）。

行为：用 HMAC 服务身份调用后台内部接口
       POST {BACKEND_BASE_URL}/api/v1/internal/jobs/badge-check
       body: {"jobKey":"badge-check:<checkDate>","checkDate":"...","mode":"SCHEDULED|MANUAL"}
返回后台的检查摘要（DF06）。云函数不直接读写业务库。

环境变量（在 FunctionGraph 控制台配置，禁止写入仓库）：
  BACKEND_BASE_URL   后端地址，如 https://studytime.example.edu
  CLOUD_INTERNAL_SECRET  与后端 studytime.cloud.internal-shared-secret 相同
  CLOUD_SERVICE_ID   默认 badge-check
"""
import datetime
import hashlib
import hmac
import json
import os
import uuid
import urllib.error
import urllib.request

PATH = "/api/v1/internal/jobs/badge-check"
BEIJING = datetime.timezone(datetime.timedelta(hours=8))


def handler(event, context=None):
    payload = event if isinstance(event, dict) else (json.loads(event) if event else {})
    if not isinstance(payload, dict):
        raise ValueError("event必须是JSON对象")
    check_date = payload.get("checkDate") or _beijing_today().isoformat()
    if datetime.date.fromisoformat(check_date).isoformat() != check_date:
        raise ValueError("checkDate必须是YYYY-MM-DD")
    mode = str(payload.get("mode") or "SCHEDULED").upper()
    if mode not in ("SCHEDULED", "MANUAL"):
        raise ValueError("mode 只支持 SCHEDULED 或 MANUAL")
    job_key = payload.get("jobKey") or "badge-check:%s" % check_date

    body = json.dumps(
        {"jobKey": job_key, "checkDate": check_date, "mode": mode},
        ensure_ascii=False,
    ).encode("utf-8")
    base = _env("BACKEND_BASE_URL").rstrip("/")
    secret = _env("CLOUD_INTERNAL_SECRET")
    service_id = os.environ.get("CLOUD_SERVICE_ID", "badge-check")

    timestamp = str(int(datetime.datetime.now(datetime.timezone.utc).timestamp()))
    nonce = uuid.uuid4().hex
    signature = _sign(secret, "POST", PATH, timestamp, nonce, body)

    request = urllib.request.Request(
        base + PATH,
        data=body,
        method="POST",
        headers={
            "Content-Type": "application/json; charset=utf-8",
            "X-Cloud-Service": service_id,
            "X-Cloud-Timestamp": timestamp,
            "X-Cloud-Nonce": nonce,
            "X-Cloud-Signature": signature,
        },
    )
    try:
        with urllib.request.urlopen(request, timeout=25) as response:
            text = response.read().decode("utf-8")
    except urllib.error.HTTPError as error:
        detail = error.read().decode("utf-8", "ignore")
        raise RuntimeError("后台返回 %s：%s" % (error.code, detail)) from error
    except urllib.error.URLError as error:
        raise RuntimeError("调用后台失败：%s" % error.reason) from error

    result = json.loads(text)
    if result.get("code") != "OK":
        raise RuntimeError("后台返回失败：%s %s" % (result.get("code"), result.get("message")))
    return result.get("data")


def _sign(secret, method, path, timestamp, nonce, body):
    body_hash = hashlib.sha256(body).hexdigest()
    canonical = "\n".join([method, path, timestamp, nonce, body_hash])
    return hmac.new(secret.encode("utf-8"), canonical.encode("utf-8"), hashlib.sha256).hexdigest()


def _beijing_today():
    return datetime.datetime.now(BEIJING).date()


def _env(name):
    value = os.environ.get(name)
    if not value:
        raise RuntimeError("缺少环境变量 %s" % name)
    return value


if __name__ == "__main__":
    # 本地自测（需先设置 BACKEND_BASE_URL 与 CLOUD_INTERNAL_SECRET）
    print(json.dumps(handler({"checkDate": _beijing_today().isoformat(), "mode": "MANUAL"}),
                     ensure_ascii=False, indent=2))
