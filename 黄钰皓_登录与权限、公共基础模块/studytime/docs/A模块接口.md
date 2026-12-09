# 成员A已实现接口

统一响应、会话、时间及其他成员约定见总体包docs/接口约定.md。


|方法及路径|权限|请求或返回|
|---|---|---|
|GET /auth/csrf|公开|token、headerName|
|POST /auth/login|公开，需CSRF|username、password；返回当前用户|
|GET /auth/me|已登录|id、username、role、displayName、alias、activeFocus、nextAction|
|POST /auth/logout|已登录|销毁会话|
|GET /subjects|已登录|启用科目列表|
|GET /admin/subjects|管理员|全部科目及version|
|POST /admin/subjects|管理员|name，最多60字|
|PUT /admin/subjects/{id}|管理员|name、enabled、version；旧版本409|
|PUT /student/me/alias|学生本人|alias、confirmAnonymous:true|
|GET /teacher/classes|教师|本人授权班级、学生成员数|
|GET /teacher/classes/{id}/statistics-access|教师且班级已授权|classId、studentCount、allowed、reason|
|GET /admin/accounts|管理员|账号编号、用户名、角色、显示名，不含密码|
|GET /admin/classes|管理员|班级编号及名称|
|POST /admin/classes|管理员|name；返回新id|
|PUT /admin/classes/{id}|管理员|name|
|PUT /admin/students/{id}/class|管理员|classId；替换该学生班级|
|PUT /admin/teachers/{id}/classes|管理员|classIds数组；整体替换授权，空数组清空|

教师统计资格接口对于不足5人的授权班级返回allowed:false，但不返回任何学习时长。未来实际统计接口应返回403 CLASS_TOO_SMALL。人数只数STUDENT成员，不含教师/管理员。班级改名目前有接口，页面以新增和分配为主。

登录示例：
```json
{"username":"student01","password":"Demo@2026"}
```
用户信息内activeFocus为null或{id,status}；WAIT_RATING时nextAction=COMPLETE_RATING，前端进入自评入口，其余为HOME。B仍须在服务端阻止待自评时开始新专注/休息，不能只靠页面。

科目更新示例：
```json
{"name":"数学","enabled":true,"version":0}
```
化名2—20位，支持汉字、字母、数字、下划线和短横线；屏蔽本人显示名及连续7位以上数字，并要求确认匿名。此校验不能识别所有真实姓名；需结合说明和人工检查。排序键由服务端生成，不接受用户指定。

