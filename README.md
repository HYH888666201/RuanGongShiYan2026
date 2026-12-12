# studytime

studytime 是学生学习时间管理与效率分析系统的小组开发工程。本版本已实现 B 模块的学习任务、专注计时、暂停与恢复、专注自评、作废记录、5 分钟休息和每日累计 180 分钟提醒。B 通过 A 的 `CurrentUser` 读取数字用户 ID，休息时间按用户持久化。正式学生登录、权限及科目管理由 A 的完整模块提供。

## 选择启动方式

| 用途 | 启动类 | 页面 |
|---|---|---|
| 本机体验任务与计时 | `FocusLocalPreview` | [本机测试页](http://127.0.0.1:8086/focus.html) |
| 使用小组登录模块联调 | `StudytimeApplication` 和 Vite | [联调页面](http://127.0.0.1:5173/focus.html) |

本机测试页使用固定学生 `student01`，打开即可创建任务和试用计时。它只监听本机 `127.0.0.1`，使用独立的 MySQL 测试库。已启动时，直接打开上表中的链接即可。

## 环境与目录

| 项目 | 要求或位置 |
|---|---|
| Java | JDK 21，IDEA 项目 SDK 和 Maven 使用同一主版本 |
| Maven | 3.9 或兼容版本 |
| Node.js | 组内使用 Node.js 24，依赖由 `npm ci` 安装 |
| MySQL | MySQL 8.4，本地默认端口 3306 |
| 后端 | [backend](backend)，使用 Spring Boot 和 MyBatis |
| 前端 | [frontend](frontend)，使用 Vue 3 和 Vite |
| 数据库 | [database](database)，包含建表、样例、验证和迁移脚本 |
| 接口与交付 | [B 模块联调说明](docs/B模块联调.md) 和 [T09 交付记录](docs/B模块T09交付记录.md) |

在 IntelliJ IDEA 选择 **File → Open**，打开 `studytime` 项目目录。若 Maven 面板尚未列出 `studytime`，用面板的添加按钮导入 [backend/pom.xml](backend/pom.xml) 并同步。项目 SDK 选 JDK 21。也可直接将该 `pom.xml` 作为 Maven 项目打开。

## 本机预览

1. 创建独立库 `studytime_t05_preview`。复制 `database/01_schema.sql` 和 `database/02_seed.sql`，把两个副本中的 `USE studytime;` 改为 `USE studytime_t05_preview;`，依次导入。随后在该库执行 `database/04_focus_presence.sql` 和 `database/05_rest_state.sql`。已有预览库可以直接补跑两份迁移。
2. 在 `frontend` 目录安装依赖并构建页面。

   ```powershell
   npm.cmd ci
   npm.cmd run build -- --config vite.t05.config.js
   ```

3. 在 IDEA 打开 [FocusLocalPreview.java](backend/src/test/java/edu/studytime/focus/FocusLocalPreview.java)。运行配置选 `studytime` 模块的 classpath，工作目录选 `backend`，并设置下列环境变量。URL 的端口使用测试库实际监听端口。

   | 变量 | 示例或说明 |
   |---|---|
   | `B_PREVIEW_DB_URL` | `jdbc:mysql://127.0.0.1:3306/studytime_t05_preview` |
   | `B_PREVIEW_DB_USER` | 测试库应用账号 |
   | `B_PREVIEW_DB_PASSWORD` | 该账号在测试库中的密码 |

4. 运行 `FocusLocalPreview`，打开 [本机测试页](http://127.0.0.1:8086/focus.html)。可新建 15–45 分钟任务，试开始、暂停、继续及作废。累计到计划的有效时长后，页面会要求 1–5 分自评，保存结果可在「我的记录」查看。

`FocusLocalPreview` 位于 `src/test`，使用 Maven 的测试 classpath。用于小组交付的后端 JAR 通过 `StudytimeApplication` 启动。

## 小组联调

1. 启动 MySQL，以管理员身份创建 `studytime` 库与本机应用账号。把示例密码替换成你的本地密码。

   ```sql
   CREATE DATABASE IF NOT EXISTS studytime CHARACTER SET utf8mb4;
   CREATE USER IF NOT EXISTS 'studytime'@'127.0.0.1' IDENTIFIED BY '替换为本地密码';
   GRANT SELECT, INSERT, UPDATE, DELETE ON studytime.* TO 'studytime'@'127.0.0.1';
   ```

   从项目根目录打开 MySQL 客户端，在管理员会话中执行这些命令。`02_seed.sql` 用于首次初始化的空业务库。已有基线的库可以重复执行 `04_focus_presence.sql` 和 `05_rest_state.sql`。

   ```text
   source database/01_schema.sql
   source database/02_seed.sql
   source database/04_focus_presence.sql
   source database/05_rest_state.sql
   source database/03_verify.sql
   ```

   使用 Docker Compose 时，从 [.env.example](.env.example) 复制一份本地 `.env` 并填写密码，运行 `docker compose up -d mysql`。空卷会执行 `01` 和 `02`，随后在该库执行 `04` 和 `05`。

2. 在 IDEA 运行 [StudytimeApplication.java](backend/src/main/java/edu/studytime/StudytimeApplication.java)。使用 `studytime` 模块的 classpath，工作目录为 `backend`。在运行配置中设置以下变量，启动端口默认为 `8080`。

   | 变量 | 本地示例 |
   |---|---|
   | `DB_URL` | `jdbc:mysql://127.0.0.1:3306/studytime?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8` |
   | `DB_USER` | `studytime` |
   | `DB_PASSWORD` | 应用账号的本地密码 |

3. 在另一个终端进入 `frontend`，执行 `npm.cmd ci` 和 `npm.cmd run dev`。打开 [联调页面](http://127.0.0.1:5173/focus.html)。Vite 会将 `/api` 代理到 `8080`。合入 A 模块后，使用课程演示学生账号完成登录和计时流程。

## 构建与测试

在 `backend` 目录执行 `mvn.cmd test` 运行默认测试，或执行 `mvn.cmd package` 生成 `target/studytime-0.1.0.jar`。真实 MySQL 接口测试使用独立测试库，导入上述建表、样例和迁移脚本后，设置 `DB_URL`、`DB_USER`、`DB_PASSWORD` 以及 `B_MYSQL_QA=true`。相关测试会写入测试任务和专注记录。

在 `frontend` 目录执行 `npm.cmd run build -- --config vite.t05.config.js`，构建产物位于 `dist`，包含 `index.html` 和 `focus.html`。

## 常见问题

| 现象 | 处理方式 |
|---|---|
| IDEA 报 JVM 目标 5 或找不到 Spring 类 | 确认 JDK 21，重新导入并同步 `backend/pom.xml`；必要时检查模块的目标字节码版本是否为 21 |
| 本机预览提示连不上 MySQL | 检查测试库端口、`B_PREVIEW_DB_*` 变量和账号授权 |
| 请求提示缺少 `last_seen_at` 或 `rest_state` | 在应用正在连接的库分别执行 `04_focus_presence.sql`、`05_rest_state.sql` |
| 联调页打开后停留在登录界面 | 确认已合入 A 模块；单独测试计时可打开本机 `8086` 的测试页 |
