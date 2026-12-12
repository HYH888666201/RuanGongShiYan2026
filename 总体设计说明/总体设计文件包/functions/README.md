# D模块云函数：原生API直连版

占比函数已支持由Java通过FunctionGraph同步执行API直接调用，无需创建APIG实例。C统计接口与Python计算函数不变。APIG模式仅作为兼容项保留，不是本项目默认部署方案。

## 占比函数与本机配置

1. 云端保留已上传的subject-ratio函数，入口handler.handler，Python3.12事件函数。无需重新上传或创建触发器。
2. 本机设置CLOUD_ENABLED=true、CLOUD_INVOKE_MODE=FUNCTIONGRAPH、CLOUD_FUNCTION_URN为目标函数URN、CLOUD_AUTH_TOKEN为具有目标项目调用权限的IAM Token。
3. Java从URN推导地域和项目ID，调用官方HTTPS /v2/{project_id}/fgs/functions/{function_urn}/invocations，使用X-Auth-Token和X-CFF-Request-Version:v1；校验真实平台调用号与函数返回一致。
4. Token有效期24小时。可在当前PowerShell运行scripts/Get-FunctionGraphToken.ps1，通过本机输入IAM用户信息获取Token，再运行scripts/Test-FunctionGraph.ps1验证；同一终端启动后端。密码与Token不显示、不写文件。
5. Token过期或权限不足会提示重新获取；获取后需要在同一终端重新启动后端。此版本不实现无人值守的Token自动刷新。
6. 这些PowerShell辅助脚本面向Windows5.1编写，待在用户电脑执行验证。本次自动化验证在Linux上的Java客户端完成。

不要把Token、IAM密码、AK/SK提交到Git或发到聊天。函数URN属于公开配置，补丁示例已填本次提供的URN。

官方接口及认证：
- https://support.huaweicloud.com/api-functiongraph/functiongraph_06_0125.html
- https://support.huaweicloud.com/api-functiongraph/functiongraph_06_0230.html
- https://support.huaweicloud.com/api-iam/iam_30_0001.html

## badge-check

上传badge-check/handler.py，事件函数入口handler.handler；配置TIMER触发器及环境变量BACKEND_BASE_URL、CLOUD_INTERNAL_SECRET、CLOUD_SERVICE_ID（默认badge-check）。后端设置相同CLOUD_INTERNAL_SECRET和CLOUD_SERVICE_ID。

BACKEND_BASE_URL必须是云函数能访问的后端HTTPS地址；云端不能用本机127.0.0.1。尚未部署可达后端时，只能先做本地验证。

每天北京时间12:00的FunctionGraph Cron表达式：

```text
CRON_TZ=Asia/Shanghai 0 0 12 * * *
```

检查截至前一天的完整自然日，后续检查允许追溯补发。手动演示调用同一handler，传入{"checkDate":"YYYY-MM-DD","mode":"MANUAL"}，并只在测试后端开启CLOUD_MANUAL_CHECK_ENABLED=true。同一天的检查jobKey相同，重试返回原摘要；每次HTTP调用生成新nonce。

官方格式依据：
- https://support.huaweicloud.com/usermanual-functiongraph/functiongraph_01_0207.html
- https://support.huaweicloud.com/usermanual-functiongraph/functiongraph_01_0204.html

## 验证边界

控制台已成功调用是用户提供的真实云证据。此补丁的Java认证与返回解析通过模拟平台接口及独立MySQL端到端测试；由于未取得用户Token，尚未由助手直接调用该真实函数。需要在本机执行Test-FunctionGraph.ps1和页面查询完成最后验证。

勋章函数的每日检查仍需云端能访问后端HTTPS；原生占比API不会自动解决后端公网可达性。main不变，按D分支到Test的流程接入。
