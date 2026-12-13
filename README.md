# 学生学习时间管理与效率分析系统

本 README 是当前集成版本的启动与第三方测试入口，适用于仓库 `main` 分支。系统已接入 A 登录权限与公共管理、B 任务与专注计时、C 个人/班级统计、D 云函数与勋章，并实现最近四个完整周预估和本人周报导出。

第三方应先完成“本地启动”和“基础/进阶验收”，再根据测试范围选择真实云调用和独立 MySQL 自动化测试。普通本地测试不需要项目组的华为云账号、IAM 密码或 Token。

> 云函数调用和勋章定时回调已经由项目组进行真实联调；当前勋章回调采用本机后端和临时 HTTPS 隧道，依赖电脑及相关进程持续运行。它不是全天候云端托管部署。测试报告应区分本地功能、自动化测试、真实云调用与持续在线能力。

## 1. 获取代码与定位工程

从本仓库选择 `main` 分支，使用 Git 克隆或下载该分支 ZIP。测试时记录实际提交号，不从成员目录单独拼装源码。

完整工程位于：

```text
总体设计说明/总体设计文件包/
├── backend/       Java 后端与自动化测试
├── frontend/      Vue 页面、CSV 导出及相关测试
├── database/      表结构、样例数据和增量迁移
├── functions/     Python 云函数、定时表达式与测试
├── scripts/       云端调用辅助脚本、勋章回调专用代理
├── docs/          接口、业务规则与设计交接材料
├── compose.yaml   MySQL 容器配置
└── .env.example   本地配置模板
```

以下命令以 **Windows PowerShell 5.1** 为例。只复制代码块，不复制终端中的 `PS C:\...>`、`>>` 提示符或报错文字。数据库命令中的 `sh -c '...'` 单引号用于让变量在容器中展开，请原样保留。

先在**解压或克隆后的仓库根目录**打开 PowerShell，执行：

```powershell
$Repo = (Get-Location).Path
$Project = Join-Path $Repo '总体设计说明\总体设计文件包'
if (-not (Test-Path -LiteralPath "$Project\backend\pom.xml")) {
    throw '请先进入仓库根目录，再执行本段命令'
}
Set-Location $Project
```

所有后续 `$Project` 均指上述完整工程路径。新终端不会继承另一个终端刚设置的变量；需要时重新设置 `$Project`，或者直接进入相应目录。

## 2. 环境要求

| 工具 | 要求 |
| --- | --- |
| Java | 完整 JDK 21，必须包含 `javac` |
| Maven | 建议 3.9.9；首次运行可访问 Maven 依赖仓库 |
| Node.js / npm | 建议 Node.js 24 LTS；最低 Node.js 22.12，依赖使用 `npm.cmd ci` 安装 |
| Docker Desktop | 启动完成并使用 Linux 容器，安装 Docker Compose |
| MySQL | Compose 使用 `mysql:8.4`，本机端口 3306 |
| Python | 3.12，用于云函数自动化测试及可选回调代理 |
| cloudflared | 仅在测试临时公网回调时需要 |

检查命令：

```powershell
java -version
javac -version
mvn -version
node --version
npm.cmd --version
python --version
docker info
docker compose version
```

默认端口为 MySQL `3306`、后端 `8080`、前端 `5173`。这些端口应可用。代码中另有成员 B 的独立预览入口，但正式第三方验收请使用下文的 `StudytimeApplication` 和统一登录首页，不使用免登录预览替代权限测试。

## 3. 首次配置与数据库启动

### 3.1 创建本地 .env

在完整工程目录执行：

```powershell
if (-not (Test-Path -LiteralPath '.env')) {
    Copy-Item -LiteralPath '.env.example' -Destination '.env'
}
notepad .env
```

在 `.env` 中填写自己设置的两套数据库密码：

```dotenv
DB_PASSWORD=自行设置的studytime数据库用户密码
MYSQL_ROOT_PASSWORD=自行设置的MySQL管理员密码
```

不要把上面的中文说明直接当作密码；请填自己的值。本地首次配置建议使用较长的英文字母和数字组合，避免 `$` 等会触发 Compose 变量插值的字符。保留其他配置模板即可。真实 `.env` 不提交 Git。

这些密码与网页演示账号密码、IAM 用户密码、回调签名密钥均不同。已有数据卷使用创建数据库时的原密码；修改 `.env` 不会自动重置数据库里的密码。

### 3.2 启动并等待 MySQL 就绪

先打开 Docker Desktop，等待引擎运行，再在完整工程目录执行整段：

```powershell
& {
    $ErrorActionPreference = 'Stop'
    docker compose -p studytime up -d mysql
    if ($LASTEXITCODE -ne 0) { throw '数据库启动失败，请检查Docker Desktop' }

    $Ready = $false
    for ($i = 0; $i -lt 30; $i++) {
        docker compose -p studytime exec -T mysql sh -c 'MYSQL_PWD=$MYSQL_PASSWORD mysql --protocol=TCP -h127.0.0.1 -u$MYSQL_USER $MYSQL_DATABASE </dev/null >/dev/null 2>&1'
        if ($LASTEXITCODE -eq 0) {
            $Ready = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $Ready) {
        docker compose -p studytime logs --tail 80 mysql
        throw 'MySQL未就绪，请保留日志并检查密码或初始化错误'
    }
    docker compose -p studytime ps
}
```

容器名通常为 `studytime-mysql-1`。`Started` 仅表示容器已启动，不等于 MySQL 已接受连接，因此需要上述就绪检查。

### 3.3 初始化与已有数据库升级

当前 Compose 对**首次创建的空数据卷**自动依次执行：

1. `01_schema.sql`：表结构。
2. `04_focus_presence.sql`：专注在线状态字段。
3. `05_rest_state.sql`：休息状态持久化。
4. `07_badge_cloud.sql`：勋章及云任务增量结构。
5. `02_seed.sql`：演示账号与历史样例。

已有数据卷不会因为更新代码而重新执行初始化。若沿用旧数据库，可补跑下面的三个可重复执行迁移；新数据库正常初始化后通常无须补跑：

```powershell
& {
    $ErrorActionPreference = 'Stop'
    foreach ($Name in @('04_focus_presence.sql','05_rest_state.sql','07_badge_cloud.sql')) {
        docker compose -p studytime cp "database/$Name" "mysql:/tmp/$Name"
        if ($LASTEXITCODE -ne 0) { throw "脚本复制失败：$Name" }
        $Command = 'MYSQL_PWD=$MYSQL_PASSWORD mysql --protocol=TCP -h127.0.0.1 --default-character-set=utf8mb4 -u$MYSQL_USER $MYSQL_DATABASE < /tmp/' + $Name
        docker compose -p studytime exec -T mysql sh -c $Command
        if ($LASTEXITCODE -ne 0) { throw "迁移失败：$Name" }
    }
}
```

迁移遇到表缺失等错误时应停止并保留日志。不要为解决启动问题执行 `docker compose down -v`、删除数据卷或重跑 `02_seed.sql`。`06_repair_seed_encoding.sql` 仅用于历史样例已损坏时的修复，不属于新库常规初始化步骤，也不应作为通用数据修复脚本反复运行。

## 4. 启动后端和前端

### 4.1 后端窗口

进入完整工程的 `backend` 目录，执行整段。这里的密码填写第 3 节设置的 `DB_PASSWORD`：

```powershell
$Project = (Resolve-Path -LiteralPath '..').Path
& {
    $ErrorActionPreference = 'Stop'
    $env:DB_USER = 'studytime'
    $env:DB_URL = 'jdbc:mysql://127.0.0.1:3306/studytime?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8'
    $Secret = Read-Host '请输入studytime数据库密码' -AsSecureString
    $Credential = New-Object System.Management.Automation.PSCredential('studytime', $Secret)
    $env:DB_PASSWORD = $Credential.GetNetworkCredential().Password
    Remove-Variable Secret, Credential

    $env:SERVER_PORT = '8080'
    $env:CLOUD_ENABLED = 'false'
    mvn spring-boot:run
}
```

看到 `Started StudytimeApplication` 后保持窗口打开。根目录 `.env` 供 Compose 使用，Spring Boot 不会自动把它读取为终端环境变量，因此不能省略上面的数据库变量设置。

此时使用本地功能测试模式：登录、任务、自评、个人/班级分钟统计、进阶预估和 CSV 导出可以测试；有分钟记录但未配置云调用时，科目占比可能显示“云端占比尚未连接”，应标记为云环境未配置，不应把本地计算伪装成真实云结果。勋章查询和规则管理使用本地数据库；自动检查发奖还需要第 8 节的云函数和回调配置。

### 4.2 前端窗口

另开终端，进入完整工程的 `frontend` 目录，执行：

```powershell
npm.cmd ci
if ($LASTEXITCODE -ne 0) { throw '前端依赖安装失败' }
npm.cmd run dev
```

打开 <http://127.0.0.1:5173/>，使用统一登录页面。前端通过 `/api` 代理访问 `127.0.0.1:8080`，使用同源 Cookie 会话。

检查后端是否可达：

```powershell
curl.exe -i http://127.0.0.1:8080/api/v1/health
```

关闭服务用对应终端中的 `Ctrl+C`。普通浏览器页面刷新不等于重启后端。

## 5. 演示账号及数据说明

仅供本地课程样例使用，统一网页密码为 **`Demo@2026`**：

| 账号 | 用途 |
| --- | --- |
| `student01`—`student06` | 六人班学生，个人统计与班级统计对照 |
| `student07`—`student10` | 四人班学生，验证小班隐私及本人周报仍可访问 |
| `teacher01` | 已授权六人班和四人班 |
| `teacher02` | 仅授权另一班级，用于越权对照 |
| `admin01` | 科目、班级、授权及勋章规则管理 |

样例账号均为虚构，密码在数据库中以 BCrypt 哈希保存。本版没有面向公众的注册和找回密码页面。测试人员修改了账号、班级、规则后应记录这些变更。

初始化历史样例覆盖 **2026-11-02 至 2026-11-29**，不会随今天自动滚动。测试固定历史分钟时应选择相应日期；“本周”“上周”和进阶预估按实际北京时间滚动，因此不能要求任意日期、任意账号始终显示预估 100。可重复的 `100、120、80、100 → 100` 断言由固定时钟自动化测试覆盖，不需要修改电脑时间或向实际业务库插入测试夹具。

## 6. 第三方人工验收

请记录测试账号、操作时间、提交号、预期与实际结果、截图或日志。以下用例在新初始化环境中执行；已有环境需核对班级归属和规则是否被改动。

| 编号 | 操作 | 预期结果 |
| --- | --- | --- |
| A01 | 学生使用错误密码登录，再使用正确密码登录 | 错误登录被拒绝；正确登录进入学生页面 |
| A02 | 学生修改化名，退出再登录 | 化名持久化；学生无管理员/教师权限 |
| A03 | 管理员新增/停用科目，调整学生班级和教师授权 | 修改持久化，角色权限有效 |
| B01 | 创建 15—45 分钟任务，开始、暂停、继续 | 状态和有效计时一致；暂停时间不计有效时长 |
| B02 | 切换标签或离开页面，再恢复 | 执行暂停/恢复校验；记录实际浏览器行为 |
| B03 | 暂停超过 3 次，或累计暂停超过计划时长 10% | 该轮作废，不计有效学习统计；等于阈值不因“超过”规则作废 |
| B04 | 累计到计划有效时长，先不评分，再退出重登 | 进入待自评；不得计入有效统计，重新登录仍需先完成自评 |
| B05 | 提交 1—5 分自评，再刷新统计 | 已完成记录计入有效分钟，重复提交不产生重复业务记录 |
| B06 | 开始 5 分钟休息，退出重登 | 休息状态可恢复；结束后由学生手动开始下一轮 |
| B07 | 验证当天累计有效学习达到 180 分钟后的提醒 | 同一天不重复产生同一提醒；该长时/时钟场景可结合自动化测试验收 |
| C01 | 学生查询今日、本周、自选历史范围及无记录范围 | 分钟口径一致；空数据明确显示，无效日期被拒绝 |
| C02 | `teacher01` 查看六人班与四人班 | 六人班提供班级统计及匿名榜；四人班拒绝班级统计，不能泄漏总分钟 |
| C03 | `teacher02` 访问未授权班级 | 被拒绝，不返回该班统计 |
| C04 | 核对匿名榜 | 不提供同班学生个人明细展开，排序遵循统计规则 |
| D01 | 学生查看勋章；管理员新增天数、名称、说明规则 | 页面可读取；新规则产生新版本，下一轮生效，历史勋章保留快照 |
| D02 | 已配置真实云环境后查询有记录日期的科目占比 | 返回真实平台请求 ID；按科目分钟计算两位小数，不使用伪造本地占比 |
| D03 | 执行云端勋章检查并验证定时调用 | 后端签名验证成功，任务有摘要；同日重复逻辑任务不重复发奖 |
| E01 | 学生查看“下周预估与本人周报” | 显示最近 4 个已结束完整周的各周分钟，当前未结束周不参与 |
| E02 | 根据 4 周分钟手算 | 固定除以 4，缺记录周计 0，四舍五入取整；差值 = 预估 − 上周分钟 |
| E03 | 点击“下载本人周报（CSV）” | CSV 包含四周日期/分钟、预估值、上周分钟和差值，均与下载时页面快照一致 |
| E04 | 四人班学生登录，下载本人周报 | 仍可下载，不受教师班级统计“至少 5 人”门槛限制 |
| E05 | 两名学生分别查看和导出本人周报 | 各自仅使用当前登录者的数据；伪造 `userId` 查询参数不能改变被查询者 |

真实计时验收需要累计真实有效运行时间，不要通过手改客户端时钟把短时操作当成已通过完整计时。跨日、周边界、长时提醒和精确阈值场景可结合固定时钟自动化测试，报告中注明测试方式。

### 进阶规则的精确定义

- 时区为 `Asia/Shanghai`，自然周为周一至周日。
- 参与平均的是当前周之前连续 4 个完整周，按时间从早到晚列出；没有有效记录的周为 0，不缩小分母。
- 下周日期为当前自然周之后的一周；预估 = 四周分钟总和 / 4，使用四舍五入取整。
- 预估较上周差值 = 预估值 − 最近一个完整周分钟。它与基础统计中的“本周分钟 − 上周分钟”是两个不同指标。
- 4 周分别为 `100、120、80、100` 时：预估为 `100`，上周为 `100`，差值为 `0`。
- 例如基准日为 `2026-12-13` 时，只统计 `11-09—11-15`、`11-16—11-22`、`11-23—11-29`、`11-30—12-06`，不统计 `12-07—12-13`。
- CSV 直接导出页面当前已加载的本人预估快照，不重新查询后计算另一套数字。若业务数据已变化，先点“刷新预估”，再下载。

统计仅纳入已完成、评分有效且已提交自评的记录；沿用按“学生＋科目＋北京时间自然日”累计原始有效毫秒、再取整为分钟的口径，暂停、休息、自评等待时间不计入有效学习分钟。停用科目的历史有效记录仍纳入历史统计。

## 7. 自动化测试与构建

### 7.1 常规测试

在**独立测试终端**中执行。后端、前端目录分别使用以下命令；这些命令不需要向第三方分发项目组的云凭证。

后端目录：

```powershell
$env:B_MYSQL_QA = 'false'
$env:CLOUD_ENABLED = 'false'
mvn test
```

前端目录：

```powershell
npm.cmd ci
if ($LASTEXITCODE -ne 0) { throw '依赖安装失败' }
node --test tests/weeklyForecastCsv.test.mjs
if ($LASTEXITCODE -ne 0) { throw 'CSV测试失败' }
npm.cmd run build -- --config vite.t05.config.js
if ($LASTEXITCODE -ne 0) { throw '前端构建失败' }
```

完整工程目录：

```powershell
python -m unittest discover -s functions/tests -v
```

后端 XML/TXT 结果位于 `backend/target/surefire-reports/`。前端产物位于 `frontend/dist/`；构建使用 `vite.t05.config.js`，同时生成统一首页和成员 B 的 `focus.html` 入口。

进阶后端测试类为 `WeeklyForecastIntegrationTest`，包含四周示例、排除本周和其他人的数据、四人班访问、空周/取整、正负差值、北京时间周日到周一边界、有效记录口径和权限验证；CSV 测试文件为 `frontend/tests/weeklyForecastCsv.test.mjs`。

**结果解释：** `BUILD SUCCESS` 不表示所有外部环境场景均已执行。未设置 `B_MYSQL_QA=true` 时，MySQL 门控用例会显示 `Skipped`；H2 和模拟 HTTP 平台测试也不能代替真实 MySQL、真实 FunctionGraph 和浏览器人工验收。应保留实际的 Tests/Failures/Errors/Skipped 数字，不固定套用其他机器的总测试数。

### 7.2 可选：运行真实 MySQL 门控用例

以下步骤会建立独立的一次性 `_qa` 数据库并写入测试数据。只在专门的测试终端执行，不对日常 `studytime` 业务库启用门控用例。首先在**完整工程目录**打开新 PowerShell，确保第 3 节 MySQL 正常运行，然后执行：

```powershell
& {
    $ErrorActionPreference = 'Stop'
    $Project = (Get-Location).Path
    if (-not (Test-Path -LiteralPath "$Project\database\01_schema.sql")) {
        throw '请在完整工程目录运行，不是在仓库根目录或backend目录'
    }
    $QaDb = 'studytime_' + [guid]::NewGuid().ToString('N').Substring(0,12) + '_qa'
    $QaFile = Join-Path $env:TEMP ($QaDb + '.sql')
    $Sql = "CREATE DATABASE $QaDb CHARACTER SET utf8mb4;`n"
    $Sql += "GRANT ALL PRIVILEGES ON $QaDb.* TO 'studytime'@'%';`n"
    $Sql += "USE $QaDb;`nSET NAMES utf8mb4;`n"
    foreach ($Name in @('01_schema.sql','04_focus_presence.sql','05_rest_state.sql','07_badge_cloud.sql','02_seed.sql')) {
        $Part = [System.IO.File]::ReadAllText("$Project\database\$Name")
        $Sql += $Part.Replace('USE studytime;', "USE $QaDb;") + "`n"
    }
    [System.IO.File]::WriteAllText($QaFile, $Sql, (New-Object System.Text.UTF8Encoding($false)))
    docker compose -p studytime cp $QaFile 'mysql:/tmp/studytime_qa_init.sql'
    if ($LASTEXITCODE -ne 0) { throw '测试库初始化脚本复制失败' }
    docker compose -p studytime exec -T mysql sh -c 'MYSQL_PWD=$MYSQL_ROOT_PASSWORD mysql --protocol=TCP -h127.0.0.1 --default-character-set=utf8mb4 -uroot < /tmp/studytime_qa_init.sql'
    if ($LASTEXITCODE -ne 0) { throw '独立测试库初始化失败' }

    $Secret = Read-Host '请输入.env中studytime数据库用户的密码' -AsSecureString
    $Credential = New-Object System.Management.Automation.PSCredential('studytime', $Secret)
    $env:DB_PASSWORD = $Credential.GetNetworkCredential().Password
    Remove-Variable Secret, Credential
    $env:DB_USER = 'studytime'
    $env:DB_URL = "jdbc:mysql://127.0.0.1:3306/${QaDb}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=UTF-8"
    $env:CLOUD_ENABLED = 'false'
    $env:B_MYSQL_QA = 'true'
    Write-Host "本次测试库：$QaDb"
    Push-Location "$Project\backend"
    try {
        mvn test
        if ($LASTEXITCODE -ne 0) { throw 'MySQL门控测试失败，请保留测试结果' }
    } finally {
        $env:B_MYSQL_QA = 'false'
        Pop-Location
    }
}
```

此终端的 `DB_URL` 会继续指向 `_qa` 库，测试后关闭该终端，不用它启动日常后端。测试库保留供复核；清理时仅删除本次打印的独立库，不删除 `studytime` 业务库。该步骤中的云平台请求仍可能使用测试替身，真实云调用另按第 8 节执行。

## 8. 可选：真实华为云功能验收

### 8.1 科目占比原生调用

由项目组演示已部署函数，或者由测试人员在自己的授权项目中部署。无需购买 APIG 专享实例。

1. 创建 Python 3.12 **事件函数**，将 `functions/subject-ratio/handler.py` 单独放在 ZIP 根目录上传；执行入口填 `handler.handler`。
2. 准备可调用目标函数的 IAM 用户。所属用户组授予目标地域的 `FunctionGraph Invoker` 权限，并配置可用的密码编程访问；启用 API MFA 的账号需要适配相应认证方式，当前辅助脚本只处理密码认证。
3. 在已设置数据库变量的后端控制终端中停止旧后端，执行下面命令。函数 URN 换成测试方自己的实际值；不要把项目组 IAM 密码和 Token 写入 README。

```powershell
Set-ExecutionPolicy -Scope Process -ExecutionPolicy RemoteSigned -Force
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Unblock-File -LiteralPath "$Project\scripts\Get-FunctionGraphToken.ps1"
Unblock-File -LiteralPath "$Project\scripts\Test-FunctionGraph.ps1"

$FunctionUrn = Read-Host '请输入目标科目占比函数完整URN'
& "$Project\scripts\Get-FunctionGraphToken.ps1" -FunctionUrn $FunctionUrn
if ([string]::IsNullOrWhiteSpace($env:CLOUD_AUTH_TOKEN)) { throw '未获取到Token' }
& "$Project\scripts\Test-FunctionGraph.ps1" -FunctionUrn $FunctionUrn
```

按提示输入的 Domain 是 **IAM 用户所属的华为云账号名**；IAM 用户名是子用户名称；密码是该 IAM 用户密码，不是网页 `student01` 密码或数据库密码。辅助脚本会设置当前终端的 `CLOUD_ENABLED`、函数 URN、调用模式和 Token。

4. 原生 API 测试预期总分钟 `150`，数学 `66.67`、英语 `33.33`，并返回与平台一致的真实 `cloudRequestId`。之后在**同一终端**进入 `backend` 并运行 `mvn spring-boot:run`，到页面查询有有效记录的日期范围，验证后端到云函数的真实调用。
5. 项目级 IAM Token 通常有效期 24 小时。此版未实现自动续期；过期后重新获取并重启后端。不要只在另一个终端更新 Token 而继续使用原来的后端进程。

辅助脚本默认值包含项目组的非秘密函数 URN，但不包含调用凭证；独立部署必须使用测试方自己的 URN 和权限。官方参考：

- <https://support.huaweicloud.com/api-functiongraph/functiongraph_06_0125.html>
- <https://support.huaweicloud.com/api-functiongraph/functiongraph_06_0230.html>
- <https://support.huaweicloud.com/api-iam/iam_30_0001.html>

### 8.2 勋章签名回调和定时触发

云函数不能访问测试电脑的 `127.0.0.1`。可以使用已经部署的可达后端 HTTPS 地址；课程临时演示可使用下面的回调专用代理和隧道。项目组此前使用的随机隧道地址已过时，不应写死到交付配置。

1. 保留一个已设置数据库环境变量的**控制终端**。停止旧 Java 后端，在该终端生成本次随机 HMAC 密钥，并在新窗口启动后端：

```powershell
& {
    $ErrorActionPreference = 'Stop'
    if ([string]::IsNullOrWhiteSpace($env:DB_PASSWORD)) { throw '请先设置数据库连接环境变量' }
    $env:CLOUD_SERVICE_ID = 'badge-check'
    $Bytes = New-Object byte[] 32
    $Random = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $Random.GetBytes($Bytes)
        $env:CLOUD_INTERNAL_SECRET = [Convert]::ToBase64String($Bytes)
    } finally {
        $Random.Dispose()
        [Array]::Clear($Bytes, 0, $Bytes.Length)
    }
    Start-Process powershell.exe -WorkingDirectory "$Project\backend" `
        -ArgumentList '-NoExit','-Command','mvn spring-boot:run'
}
```

2. 新开代理终端，在完整工程目录执行并保持运行：

```powershell
python -u scripts/badge_callback_relay.py
```

看到 `Badge relay ready` 后，代理监听 `127.0.0.1:18081`，仅转发 `POST /api/v1/internal/jobs/badge-check` 到 `127.0.0.1:8080`。其他路径不开放；签名验证仍在 Java 后端执行。

3. 安装 cloudflared 后另开隧道终端，执行并保持运行：

```powershell
cloudflared tunnel --protocol http2 --url http://127.0.0.1:18081
```

记录本次输出的 `https://...trycloudflare.com` 地址。需要看到 `Registered tunnel connection` 才表示隧道连接已建立。匿名隧道分配返回 429 时先等待后再试，不连续快速重试。安装与临时隧道说明见 <https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/>。

4. 在 FunctionGraph 创建另一个 Python 3.12 **事件函数**，将 `functions/badge-check/handler.py` 单独打包为 ZIP 根文件上传。入口 `handler.handler`，超时设为 60 秒。在函数设置中配置：

| 云函数环境变量 | 值 |
| --- | --- |
| `BACKEND_BASE_URL` | 本次生成的 HTTPS 基地址，不附加 API 路径 |
| `CLOUD_SERVICE_ID` | `badge-check` |
| `CLOUD_INTERNAL_SECRET` | 与本地 Java 后端本次启动时使用的随机密钥完全相同 |

复制签名密钥时，在第 1 步的**控制终端**执行：

```powershell
if ([string]::IsNullOrWhiteSpace($env:CLOUD_INTERNAL_SECRET)) {
    throw '当前终端没有密钥，请回到生成密钥的控制终端'
}
Set-Clipboard -Value $env:CLOUD_INTERNAL_SECRET
```

随后直接粘贴到云函数的 `CLOUD_INTERNAL_SECRET` 值中并保存，不在聊天、截图或日志中展示密钥。后端子进程已继承启动时的环境变量；更换密钥后必须重启后端并同步修改云函数。

5. 确认 MySQL、Java 后端、Python 代理、隧道均在运行。创建测试事件 `{}` 并测试。预期返回 `status: SUCCEEDED`，含 `jobKey`、检查范围、扫描人数、勋章新增/跳过数量。代理应输出 `Badge callback HTTP 200`。新增奖章为 0 可以是正常结果；同一日期逻辑任务再次请求会返回已保存摘要，不能要求每次都新增奖章。
6. 创建 TIMER，固定频率 `3m`，启用且附加信息留空。不要再手动点击测试，等待自动回调。保存代理新增的 HTTP 200 和平台自动执行日志，证明定时链路；日志列表上报可能延迟，可结合调用指标和代理记录核对。
7. 验证后停用或删除 3 分钟测试触发器，创建正式每日触发器，Cron 为：

```text
CRON_TZ=Asia/Shanghai 0 0 12 * * *
```

每天北京时间 12:00 处理截至前一天的有效学习记录。管理员新规则对下一轮生效；已获勋章保留对应历史快照。同一逻辑任务使用幂等键防止重复发奖。

电脑重启后，数据库容器、后端、代理、隧道均需恢复；终端中的 Token/数据库密码/签名密钥不会保留。重新生成密钥后同步更新云端；隧道重启后地址通常变化，也要更新 `BACKEND_BASE_URL`。关机或停止本地演示时，停用定时触发器，避免它继续访问失效地址。官方定时配置参考：<https://support.huaweicloud.com/usermanual-functiongraph/functiongraph_01_0207.html>。

## 9. 常见问题

| 现象 | 排查或处理 |
| --- | --- |
| Docker 报 `dockerDesktopLinuxEngine` 管道不存在 | 打开 Docker Desktop，等待 Linux 引擎启动；先运行 `docker info` |
| 数据库 `Connection refused`，3306 不通 | 检查 `docker compose -p studytime ps`，启动容器并等待就绪 |
| 容器已启动，但 socket 文件不存在 | 初始化尚未完成，使用第 3 节 TCP 就绪检查 |
| MySQL `Access denied` | 核对实际数据库用户密码；不要用网页密码或 IAM 密码，不要通过删卷解决 |
| 登录页显示“服务处理失败” | 点击登录后读取 Java 后端新增的 `ERROR` 和最深层 `Caused by`；先查数据库连接 |
| 勋章接口提示缺列/缺表 | 核对在后端实际连接的数据库中执行过 `07_badge_cloud.sql` |
| 中文数据已是乱码 | 查看数据库字段及 HEX，区分数据已损坏还是终端显示问题；新库按 UTF-8 初始化，历史修复另行备份处理 |
| PowerShell 禁止运行 `.ps1` | 当前终端使用 `Set-ExecutionPolicy -Scope Process -ExecutionPolicy RemoteSigned -Force`，并仅对已确认来源的脚本执行 `Unblock-File` |
| `py.exe` 存在但运行失败 | 使用已安装的真实 `python.exe`；先确认 `python --version`，不能只根据找到命令就认为可用 |
| 云端认证 401/403 或 Token 过期 | 检查 IAM Domain、用户、密码、调用权限及 API MFA；更新当前终端 Token 并重启后端 |
| 云函数报 `No module named index` | 核对 ZIP 根目录是 `handler.py`，入口是 `handler.handler` |
| 隧道有地址但云端回调失败 | 检查已注册连接、代理 18081、后端 8080、数据库及双方密钥是否一致 |
| CSV 预估不是 100 | 根据实际最近四个完整周重算；100 是指定示例的结果，不是固定返回值 |
| 本人可下载但教师四人班统计被拒绝 | 这是两个不同权限范围，属于预期行为 |
| `BUILD SUCCESS` 同时有 `Skipped` | 门控测试未运行，按第 7 节区分，不能报告为全部用例执行通过 |
| LF 将被替换为 CRLF 的 Git 警告 | 行尾规范提示，本身不表示运行或提交失败 |
| GitHub 连接超时、reset | 检查网络和实际代理设置；不重复提交、不关闭 TLS 校验、不强制推送 |

## 10. 测试交付记录

第三方测试报告建议至少保留：

- main 提交号（Git 克隆中运行 `git rev-parse HEAD`）、测试日期、操作系统及工具版本。
- 使用新初始化库还是已有升级库，测试账号与变更记录。
- 后端 Tests/Failures/Errors/Skipped，CSV 测试、Python 测试和前端构建结果。
- 权限边界、待自评恢复、个人/班级统计及进阶页面截图；实际下载的本人 CSV。
- 若验收真实云功能，记录函数名称、平台请求 ID、执行结果、定时设置和代理状态，不记录 Token、密码或签名密钥。
- 未执行的长时/跨日/真实云场景，以及临时隧道、本机持续运行和 Token 续期限制。

代码使用的实时配置和测试结果是判断依据。`docs/` 和各成员目录中包含阶段性设计/交接材料，其中的“待接入”“尚未实现”等历史状态不应作为当前 main 的功能状态；正式启动及测试统一按本 README 和实际 main 代码执行。

<!-- badge-demo-guide:start -->
## 勋章发放与断签演示（第三方测试补充）

main 随附历史测试数据准备工具，可在本机生成“连续6天、尚未获奖”的专用账号，再验证七天发奖、断签归零及新一轮1天。每台电脑账号独立生成，密码沿用各自初始化的 student01。

- [勋章演示操作说明](总体设计说明/总体设计文件包/docs/勋章演示步骤.md)
- [演示数据脚本](总体设计说明/总体设计文件包/scripts/badge_demo.py)

先按本 README 完成本地环境及云函数回调配置，再进入统一工程根目录执行：

```powershell
python .\scripts\badge_demo.py prepare
```

脚本输出各阶段的云函数测试事件；发奖仍由真实后端检查完成。历史样例只用于压缩演示时间，断签不撤销历史勋章。不要提交本机状态文件、数据库导出或云端密钥。
<!-- badge-demo-guide:end -->
