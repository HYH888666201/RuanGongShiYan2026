[CmdletBinding()]
param([string]$FunctionUrn = 'urn:fss:cn-north-4:6d8679842aa647c292c85ec46d757bac:function:default:studytime-subject-ratio:latest')
$ErrorActionPreference = 'Stop'
if ([string]::IsNullOrWhiteSpace($env:CLOUD_AUTH_TOKEN)) { throw '请先在当前终端运行Get-FunctionGraphToken.ps1' }
if ($FunctionUrn -notmatch '^urn:fss:([a-z0-9-]+):([a-fA-F0-9]{32}):function:[A-Za-z0-9_-]+:[A-Za-z0-9_-]+:[A-Za-z0-9_-]+$') { throw '函数URN格式不正确' }
$CloudTestRegion=$Matches[1]; $CloudTestProject=$Matches[2]
$CloudTestUrl="https://functiongraph.$CloudTestRegion.myhuaweicloud.com/v2/$CloudTestProject/fgs/functions/$FunctionUrn/invocations"
$CloudTestPayload=@{
    requestId=[guid]::NewGuid().ToString()
    from='2026-12-01'; to='2026-12-07'; totalMinutes=150
    subjects=@(
        @{subjectId=1;subjectName='数学';minutes=100}
        @{subjectId=2;subjectName='英语';minutes=50}
    )
} | ConvertTo-Json -Depth 8 -Compress
$CloudTestResponse=Invoke-WebRequest -UseBasicParsing -Uri $CloudTestUrl -Method Post `
    -Headers @{'X-Auth-Token'=$env:CLOUD_AUTH_TOKEN;'X-CFF-Request-Version'='v1'} `
    -ContentType 'application/json; charset=utf-8' `
    -Body ([System.Text.Encoding]::UTF8.GetBytes($CloudTestPayload)) -TimeoutSec 30
$CloudTestError=[string]$CloudTestResponse.Headers['X-Func-Err-Code']
$CloudTestFailed=[string]$CloudTestResponse.Headers['X-Is-Func-Err']
if (($CloudTestError -and $CloudTestError -ne '0') -or $CloudTestFailed -in @('true','1')) { throw '函数执行失败，请查看FunctionGraph日志' }
$CloudTestData=$CloudTestResponse.Content | ConvertFrom-Json
$CloudTestId=[string]$CloudTestResponse.Headers['X-Cff-Request-Id']
for ($i=0;$i -lt 4;$i++) {
    if ($CloudTestData.PSObject.Properties.Name -contains 'result') {
        if ($CloudTestData.status -ne 200) { throw 'FunctionGraph同步执行返回失败状态' }
        if ($CloudTestData.request_id) {
            if ($CloudTestId -and $CloudTestId -ne $CloudTestData.request_id) { throw '平台调用号不一致' }
            $CloudTestId=[string]$CloudTestData.request_id
        }
        if ($CloudTestData.result -is [string]) { $CloudTestData=$CloudTestData.result | ConvertFrom-Json }
        else { $CloudTestData=$CloudTestData.result }
    } elseif ($CloudTestData.PSObject.Properties.Name -contains 'statusCode') {
        if ($CloudTestData.statusCode -ne 200) { throw '函数业务返回失败状态' }
        $CloudTestBody=$CloudTestData.body
        if ($CloudTestData.isBase64Encoded -eq $true) {
            $CloudTestBody=[System.Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($CloudTestBody))
        }
        $CloudTestData=$CloudTestBody | ConvertFrom-Json
    } else { break }
}
if (-not $CloudTestId -or $CloudTestId -ne $CloudTestData.cloudRequestId) { throw '缺少或不匹配平台调用号' }
if ($CloudTestData.status -ne 'OK' -or $CloudTestData.totalMinutes -ne 150) { throw '占比函数结果不符合预期' }
$CloudTestData | ConvertTo-Json -Depth 10
Write-Host '原生API调用成功：不需要APIG实例。' -ForegroundColor Green
