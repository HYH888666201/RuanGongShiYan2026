# 学生学习时间管理与效率分析系统：总体与公共工程

本包对应项目组总体与共享基础，包含设计、建表、演示数据、公共工程及接口约定。登录、权限、班级科目管理、A页面和测试已移至成员A模块包。任务计时、自评提交、统计、提醒、勋章和真实FunctionGraph调用尚待B/C/D接入。不能将本包作为全部基础功能已完成的提交物。

## 分支归属与使用顺序
本包标注为main公共文件基线。先把studytime内容作为仓库根目录，公共计划书、需求文档和总体设计也保存在main。使用已经建立的test与4个成员分支；A在A分支中补入A模块包，不向main直接上传未验证功能。

开发顺序为成员分支→test联调→main。main最终同时包含公共文档和各成员通过验证的代码。以下启动和测试命令适用于A代码已补入的成员分支，或A已合入的test/main；最初公共骨架单独不提供完整登录。

详细文件路径、首次归属和合并规则见docs/分支与文件归属.md。

## 目录
- backend：Spring Boot服务及A模块集成测试。
- frontend：Vue页面及package-lock.json。
- database：01_schema.sql建表；02_seed.sql样例；03_verify.sql核对。
- docs：概要设计、接口约定、业务边界、人员交接、验证记录。
- functions：成员D接入说明，当前没有部署云函数。

## 统一环境
JDK 21（含javac）、Maven 3.9.9、Node.js 24 LTS或至少22.12、MySQL 8.4系列。后端Spring Boot 3.5.16、MyBatis starter 3.0.5；前端Vue 3.5.47、Vite 8.4.1。首次安装需要访问Maven Central和npm源。

## 本地启动（PowerShell示例）
在studytime根目录复制配置，编辑为自行设置的本地密码：
```powershell
Copy-Item .env.example .env
notepad .env
docker compose up -d mysql
```
Docker首次创建空数据卷时自动执行01、02脚本。再次启动不会重复初始化；不要为了试跑删除已有卷。没有Docker时，可在本机MySQL创建studytime数据库和独立业务账号，授予该库权限，再顺序运行01_schema.sql、02_seed.sql。不要用root作为应用账号。

另开后端终端：
```powershell
cd backend
$env:DB_USER="studytime"
$env:DB_PASSWORD="这里填写与.env一致的本地密码"
mvn test
mvn spring-boot:run
```
根目录.env供Docker Compose使用，Spring Boot不会自动读取它，因此后端终端仍需设置DB_PASSWORD。默认数据库地址为localhost:3306/studytime；可用DB_URL覆盖。Linux/macOS对应使用export设置环境变量。

另开前端终端：
```powershell
cd frontend
npm ci
npm run dev
```
打开http://127.0.0.1:5173。开发代理把/api转发到8080，使用同源Cookie会话，不需关闭浏览器安全策略。生产部署需由同一HTTPS站点代理前端和/api，设置SESSION_COOKIE_SECURE=true。

## 演示账号
仅限本地课程样例，统一密码Demo@2026：
|账号|用途|
|---|---|
|student01—student06|六人班学生|
|student07—student10|四人班学生|
|teacher01|授权六人班、四人班|
|teacher02|仅授权第三班，用于越权对比|
|admin01|管理员|
密码以BCrypt哈希写入数据库。部署到可公开访问的环境前应更换所有演示密码，不提交.env或云密钥。本版不提供注册、找回密码、账号新增页面；教学账号通过初始化脚本建立。

## 核对顺序
1. 用student01登录，查看科目、修改化名；直接请求管理员接口应被拒绝。
2. 用admin01新增/停用科目、新增班级，调整学生归属和教师授权。
3. 用teacher01检查六人班、四人班的统计资格；未授权班级返回403。四人班不给出班级学习数据；达到5人后才有统计资格。
4. 后续C模块所有统计接口必须调用TeacherAccessPolicy.requireStatistics。当前页面只显示资格，不伪造尚未接入的统计结果。
5. 待自评入口需配合B模块生成WAIT_RATING记录后联调；当前已实现登录恢复跳转提示，评分提交不在A模块。
6. 运行database/03_verify.sql核对初始化数据。固定样例覆盖2026-11-02至11-29，六名学生各周为100、120、80、100分钟；日期不会随当天自动滚动。

## 检查命令
```powershell
cd backend
mvn test
cd ../frontend
npm ci
npm run build
```
当前执行环境只有Java运行时，后端验证使用-Pverification-ecj改用Eclipse编译器；组员安装完整JDK后直接mvn test即可。测试使用H2和A模块最小表，不等于MySQL全表及云端验收，详见docs/验证记录.md。

## 协作
使用A分支、B分支、C分支、D分支四个成员分支，test用于集成验证，main保存稳定代码和公共文档。当前未连接或推送GitHub仓库。本次仅整理应提交的文件，操作前保留已有仓库工作。公共字段、依赖和接口变更先协调，再在本人分支提交，经test验证后进入main。
