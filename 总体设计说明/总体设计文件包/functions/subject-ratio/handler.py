# -*- coding: utf-8 -*-
"""FunctionGraph 函数：subject-ratio（I02 云端占比计算）

输入 event（JSON）：
{
  "requestId": "9b2f0c1a-...",
  "from": "2026-11-02",
  "to": "2026-11-08",
  "totalMinutes": 150,
  "subjects": [
    {"subjectId": 1, "subjectName": "数学", "minutes": 100},
    {"subjectId": 2, "subjectName": "英语", "minutes": 50}
  ]
}

输出（JSON）：
{
  "cloudRequestId": "<云平台调用号>",
  "status": "OK" | "EMPTY",
  "from": "...", "to": "...",
  "totalMinutes": 150,
  "ratios": [{"subjectId": 1, "subjectName": "数学", "minutes": 100, "ratioPercent": "66.67"}],
  "computedAt": "2026-12-08T09:00:00Z"
}

规则：百分比保留两位小数（四舍五入，不暗中调整合计）；totalMinutes 为 0 时返回 EMPTY，
不除零；输入不合法抛 ValueError（平台记录失败，不返回假成功）。
"""
import datetime
import base64
import hmac
import os
import json
import uuid
from decimal import Decimal, ROUND_HALF_UP


def handler(event, context=None):
    event = _as_dict(event)
    if "httpMethod" not in event:
        return _compute(event, context)
    try:
        if event.get("httpMethod") != "POST":
            return _http(405, {"message": "仅支持POST"})
        token = os.environ.get("CLOUD_SERVICE_TOKEN", "")
        if not token:
            raise RuntimeError("服务令牌未配置")
        headers = {str(k).lower(): str(v) for k, v in (event.get("headers") or {}).items()}
        if not hmac.compare_digest(headers.get("authorization", ""), "Bearer " + token):
            raise PermissionError("服务身份验证失败")
        body = event.get("body", "")
        if event.get("isBase64Encoded", False):
            try:
                body = base64.b64decode(body, validate=True).decode("utf-8")
            except (ValueError, UnicodeError) as exc:
                raise ValueError("body编码错误") from exc
        if not _request_id(context):
            raise RuntimeError("缺少平台调用号，不能标记为真实云调用")
        return _http(200, _compute(_as_dict(body), context))
    except PermissionError as exc:
        return _http(401, {"message": str(exc)})
    except (ValueError, TypeError, KeyError) as exc:
        return _http(400, {"message": "请求数据不合法"})
    except RuntimeError as exc:
        return _http(503, {"message": str(exc)})


def _http(status, data):
    return {"statusCode": status, "isBase64Encoded": False,
            "headers": {"Content-Type": "application/json; charset=utf-8"},
            "body": json.dumps(data, ensure_ascii=False)}


def _compute(payload, context=None):
    _validate(payload)

    cloud_request_id = _request_id(context) or "local-" + str(uuid.uuid4())
    total_minutes = int(payload["totalMinutes"])
    computed_at = datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    if total_minutes == 0:
        return {
            "cloudRequestId": cloud_request_id,
            "status": "EMPTY",
            "from": payload["from"],
            "to": payload["to"],
            "totalMinutes": 0,
            "ratios": [],
            "computedAt": computed_at,
        }

    ratios = []
    for item in payload["subjects"]:
        minutes = int(item["minutes"])
        percent = (Decimal(minutes) * Decimal(100) / Decimal(total_minutes)).quantize(
            Decimal("0.01"), rounding=ROUND_HALF_UP
        )
        ratios.append(
            {
                "subjectId": int(item["subjectId"]),
                "subjectName": str(item["subjectName"]),
                "minutes": minutes,
                "ratioPercent": format(percent, "f"),
            }
        )

    return {
        "cloudRequestId": cloud_request_id,
        "status": "OK",
        "from": payload["from"],
        "to": payload["to"],
        "totalMinutes": total_minutes,
        "ratios": ratios,
        "computedAt": computed_at,
    }


def _as_dict(event):
    if isinstance(event, (str, bytes)):
        event = json.loads(event)
    if not isinstance(event, dict):
        raise ValueError("event必须是JSON对象")
    return event


def _validate(payload):
    request_id = payload.get("requestId")
    if not request_id or not str(request_id).strip():
        raise ValueError("requestId 不能为空")
    try:
        date_from = datetime.date.fromisoformat(str(payload["from"]))
        date_to = datetime.date.fromisoformat(str(payload["to"]))
    except Exception as exc:  # noqa: BLE001 - 统一转成输入错误
        raise ValueError("from/to 必须是 YYYY-MM-DD") from exc
    if date_from.isoformat() != str(payload["from"]) or date_to.isoformat() != str(payload["to"]):
        raise ValueError("日期必须是YYYY-MM-DD")
    if date_from > date_to:
        raise ValueError("from 不能晚于 to")
    subjects = payload.get("subjects")
    if not isinstance(subjects, list):
        raise ValueError("subjects 必须是数组")
    total = payload.get("totalMinutes")
    if type(total) is not int or total < 0:
        raise ValueError("totalMinutes 必须是非负整数")
    subtotal = 0
    seen = set()
    for item in subjects:
        if not isinstance(item, dict):
            raise ValueError("subjects 元素必须是对象")
        if type(item.get("subjectId")) is not int or item["subjectId"] <= 0:
            raise ValueError("subjectId 必须为正整数")
        if item["subjectId"] in seen:
            raise ValueError("subjectId不能重复")
        seen.add(item["subjectId"])
        if not str(item.get("subjectName", "")).strip():
            raise ValueError("subjectName 不能为空")
        minutes = item.get("minutes")
        if type(minutes) is not int or minutes < 0:
            raise ValueError("minutes 必须是非负整数")
        subtotal += minutes
    if subtotal != total:
        raise ValueError("totalMinutes 与科目分钟合计不一致")
    if total > 0 and not subjects:
        raise ValueError("totalMinutes 大于 0 时 subjects 不能为空")


def _request_id(context):
    if context is None:
        return None
    for name in ("getRequestID", "getRequestId", "request_id", "requestId"):
        value = getattr(context, name, None)
        if callable(value):
            value = value()
        if value:
            return str(value)
    return None


if __name__ == "__main__":
    # 本地自测：python handler.py
    print(json.dumps(handler({
        "requestId": "local-1",
        "from": "2026-11-02",
        "to": "2026-11-08",
        "totalMinutes": 150,
        "subjects": [
            {"subjectId": 1, "subjectName": "数学", "minutes": 100},
            {"subjectId": 2, "subjectName": "英语", "minutes": 50},
        ],
    }), ensure_ascii=False, indent=2))
