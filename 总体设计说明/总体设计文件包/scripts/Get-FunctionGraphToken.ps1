[CmdletBinding()]
param(
    [string]$AccountName,
    [string]$IamUserName,
    [string]$FunctionUrn = 'urn:fss:cn-north-4:6d8679842aa647c292c85ec46d757bac:function:default:studytime-subject-ratio:latest'
)
$ErrorActionPreference = 'Stop'
if ($FunctionUrn -notmatch '^urn:fss:([a-z0-9-]+):([a-fA-F0-9]{32}):function:[A-Za-z0-9_-]+:[A-Za-z0-9_-]+:[A-Za-z0-9_-]+$') {
    throw '函数URN格式不正确'
}
$CloudIamRegion = $Matches[1]
$CloudIamProject = $Matches[2]
if ([string]::IsNullOrWhiteSpace($AccountName)) {
    $AccountName = Read-Host '请输入IAM用户所属的华为云账号名（Domain名称）'
}
if ([string]::IsNullOrWhiteSpace($IamUserName)) {
    $IamUserName = Read-Host '请输入IAM用户名'
}
if ([string]::IsNullOrWhiteSpace($AccountName) -or [string]::IsNullOrWhiteSpace($IamUserName)) {
    throw '账号名和IAM用户名不能为空'
}
$CloudIamSecret = Read-Host '请输入IAM用户密码（不会显示）' -AsSecureString
Remove-Item Env:CLOUD_AUTH_TOKEN -ErrorAction SilentlyContinue
try {
    $CloudIamCredential = New-Object System.Management.Automation.PSCredential($IamUserName, $CloudIamSecret)
    $CloudIamPayload = @{
        auth = @{
            identity = @{
                methods = @('password')
                password = @{
                    user = @{
                        name = $IamUserName.Trim()
                        password = $CloudIamCredential.GetNetworkCredential().Password
                        domain = @{ name = $AccountName.Trim() }
                    }
                }
            }
            scope = @{ project = @{ id = $CloudIamProject } }
        }
    }
    $CloudIamBody = $CloudIamPayload | ConvertTo-Json -Depth 10 -Compress
    $CloudIamResponse = Invoke-WebRequest -UseBasicParsing `
        -Uri "https://iam.$CloudIamRegion.myhuaweicloud.com/v3/auth/tokens" `
        -Method Post -ContentType 'application/json; charset=utf-8' `
        -Body ([System.Text.Encoding]::UTF8.GetBytes($CloudIamBody)) `
        -MaximumRedirection 0 -TimeoutSec 30
    $CloudIamToken = [string]$CloudIamResponse.Headers['X-Subject-Token']
    $CloudIamData = $CloudIamResponse.Content | ConvertFrom-Json
    if ([string]::IsNullOrWhiteSpace($CloudIamToken) -or $CloudIamData.token.project.id -ne $CloudIamProject) {
        throw 'IAM没有返回目标项目的Token'
    }
    $env:CLOUD_AUTH_TOKEN = $CloudIamToken
    $env:CLOUD_FUNCTION_URN = $FunctionUrn
    $env:CLOUD_INVOKE_MODE = 'FUNCTIONGRAPH'
    $env:CLOUD_ENABLED = 'true'
    Remove-Item Env:CLOUD_FUNCTIONGRAPH_ENDPOINT -ErrorAction SilentlyContinue
    Write-Host "项目级Token已获取，有效期至：$($CloudIamData.token.expires_at)" -ForegroundColor Green
    Write-Host 'Token只保留在当前终端环境中，不显示、不写文件。请在同一终端测试或启动后端。'
} catch {
    Remove-Item Env:CLOUD_AUTH_TOKEN -ErrorAction SilentlyContinue
    $CloudIamStatus = 0
    if ($_.Exception.Response) { $CloudIamStatus = [int]$_.Exception.Response.StatusCode }
    throw "获取IAM Token失败（HTTP $CloudIamStatus）。请检查网络、账号名、IAM用户名/密码及项目权限。不要发送密码或Token。"
} finally {
    Remove-Variable CloudIamSecret,CloudIamCredential,CloudIamPayload,CloudIamBody,CloudIamResponse,CloudIamToken,CloudIamData -ErrorAction SilentlyContinue
}
