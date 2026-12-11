# T05 任务与专注联调

项目根目录沿用总体设计文件包。用 IntelliJ IDEA 打开 [backend/pom.xml](../backend/pom.xml) 为 Maven 项目，项目 SDK 选择 JDK 21。前端位于同一个工作目录的 [frontend](../frontend)。

## 合并与启动

1. 先同步小组基线和 A 的登录、权限、科目代码。请用本项目的 B 模块变动补入既有 B 分支。
2. 新建开发数据库时依次执行 [01_schema.sql](../database/01_schema.sql)、[02_seed.sql](../database/02_seed.sql)、[04_focus_presence.sql](../database/04_focus_presence.sql)、[05_rest_state.sql](../database/05_rest_state.sql)。已有小组基线的数据库可直接补跑 `04`、`05`。两份迁移均可重复执行。
3. 在 IDEA 的后端运行配置使用 DB_URL、DB_USER、DB_PASSWORD 启动 StudytimeApplication。连接时区按小组 application.yml 中的 UTC 配置。
4. 在 frontend 运行 npm.cmd ci 和 npm.cmd run dev。在 A 模块合入后访问 http://127.0.0.1:5173/focus.html，可用小组现有的学生登录进入 B 页面。正式学生首页可导入 frontend/src/focus/FocusWorkspace.vue。

统一前端构建可用 npm.cmd run build。需要同时产出单独的 focus.html 联调入口时，运行 npm.cmd run build -- --config vite.t05.config.js。共享 App.vue 留给 A 接入，公共 api.js 已兼容 Idempotency-Key、动态 CSRF 头和离开时的 keepalive 请求。

## 接口字段补充

所有路径以 `/api/v1` 开头。沿用公共响应 `code`、`message`、`data`、`requestId` 和小组的 `JSESSIONID`、CSRF 验证。A 的 `CurrentUser` 使用会话中的数字用户 ID 查找启用账号，B 校验学生角色并按本人 ID 读写。专注和任务 ID 使用正整数，时间为 UTC ISO 8601，时长为整数毫秒。

| 方法与路径 | 请求与返回 |
|---|---|
| GET /student/tasks | 本人的任务，包含 id、subjectId、title、plannedDurationMs、createdAt |
| POST /student/tasks | title、subjectId、plannedDurationMs，时长默认 1500000，范围 900000–2700000 |
| GET /student/focus/active | 当前会话或 null，包含 status、remainingMs、version、pauseCount、pauseTotalMs 等 |
| POST /student/focus/recover | 页面重新进入时恢复，待自评直接返回 WAIT_RATING |
| POST /student/focus | taskId 与 Idempotency-Key |
| POST /student/focus/{id}/pause | eventKey、triggerKind、version；同一暂停期间多事件合并 |
| POST /student/focus/{id}/resume、finish、void | version；finish 依据服务端有效时长，void 保存作废原因 |
| POST /student/focus/{id}/heartbeat | version；用于确认当前运行区间仍活跃 |
| POST /student/focus/{id}/rating | rating、version 与 Idempotency-Key；返回完成记录和 dayTotals |
| GET /student/focus/records | 本人已完成或作废的记录，包含有效时长、自评、起止时间或 voidReason |
| GET /student/rest | 读取本人当前休息，`data` 为 `startedAt`、`endsAt` 或 `null`。用于重新进入页面时恢复倒计时。 |
| POST /student/rest | 手动开启 5 分钟休息，返回 `startedAt` 和 `endsAt`。已有休息时返回原时间。活动专注含待自评时返回 `409 ACTIVE_FOCUS`。 |
| GET /student/reminders | 当日提示及以往未确认弹窗 |
| POST /student/reminders/{date}/ack | 持久化 popupShownAt，重复确认保持原时间 |

客户端为状态修改发送收到的 `version`。缺少请求键、无效时长或自评返回 `BAD_REQUEST`。同请求键改内容返回 `IDEMPOTENCY_CONFLICT`，旧版本返回 `VERSION_CONFLICT`，存在活动流程返回 `ACTIVE_FOCUS`，计时未到点返回 `FOCUS_NOT_FINISHED`。查询他人的会话返回 `NOT_FOUND`。休息结束前发起一次新的专注，即使换一个会话也返回 `409 REST_ACTIVE`。

作废原因包括 MANUAL、PAUSE_COUNT_LIMIT、PAUSE_DURATION_LIMIT。暂停次数等于 3 或累计时长等于计划的 10% 时仍可继续。跨日从有效分段拆分到北京时间各自然日，按同日同科目合计毫秒后向下取整。评分时同一事务更新有效记录、跨日明细、当日提醒及幂等结果。补评历史记录不会为今天生成提醒，已经生成但未确认的提醒仍可补显示。

## 需和组员确认

- 黄钰皓与吴炫晖对照小组 V1.1 `openapi.yaml` 核对 B 路由，确认休息恢复所用的 `GET /student/rest` 及 `05_rest_state.sql` 如何合入共享基线。当前心跳每 5 秒发送一次，服务端在 25 秒未收到心跳后按最后一次确认时间截断。请用组内浏览器核对标签切换、最小化和关闭。
- 阿依登与吴炫晖确认完成记录沿 focus_day_total 读取，区分单条记录有效秒数与按日同科目汇总后截断的分钟。180 分钟提醒以该日各科目分钟之和为准。
- 康熙与吴炫晖确认勋章读取 COMPLETED 且已自评的记录和 focus_session.badge_date。跨日优先选有效毫秒最多的一天，相等取计时结束日。补评使用原计时日期。

## 验证入口

在 IDEA 中可以直接运行 `FocusRolloverTest`。接好独立 MySQL 测试库并导入基线、样例和 `04`、`05` 后，将 `B_MYSQL_QA` 设为 `true`，再运行 `FocusMySqlTest`。实际登录、浏览器离开事件和小组共享首页由组员继续验收。
