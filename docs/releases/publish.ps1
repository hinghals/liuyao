#Requires -Version 5.1
<#
    发布 GitHub Release 并上传 APK 附件。

    token 从文件读，**不要贴在命令行上**（那会进 shell 历史和转录）：
        1) 建 %USERPROFILE%\.gh-token，内容只有一行：ghp_xxx
        2) .\publish.ps1

    用法：
        .\publish.ps1                       # 发 v0.2.2（默认）
        .\publish.ps1 -Tag v0.3.0 -DryRun    # 只打印将发送的内容

    需要 token 有 repo 权限（classic: repo；fine-grained: Contents=Read/Write）。
#>
param(
    [string]$Tag = "v0.2.2",
    [string]$Repo = "hinghals/liuyao",
    [string]$TokenFile = "$env:USERPROFILE\.gh-token",
    [string]$Proxy = "http://127.0.0.1:7890",
    [string]$Apk = "",
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Resolve-Path (Join-Path $here "..\..") | Select-Object -ExpandProperty Path

[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

# ---- token ----
# 优先级：环境变量 GH_TOKEN → %USERPROFILE%\.gh-token → git 已保存的凭据。
# 最后一条是关键：`git push` 能免密，说明 credentials helper 里已经有一份
# 有写权限的凭据，发布复用它即可，不必让用户再单独造一个 PAT。
$token = $env:GH_TOKEN
if (-not $token -and (Test-Path $TokenFile)) {
    $token = (Get-Content $TokenFile -Raw).Trim()
}
if (-not $token) {
    $env:GIT_TERMINAL_PROMPT = "0"
    $cred = "protocol=https`nhost=github.com`n`n" | git credential fill 2>&1
    if ($LASTEXITCODE -eq 0) {
        $token = ($cred | Select-String '^password=(.*)$').Matches.Groups[1].Value
    }
    if ($token) {
        Write-Host "[i] 使用 git 凭据管理器里已保存的 token" -ForegroundColor DarkGray
    }
}
if (-not $token) {
    if ($DryRun) {
        $token = "DRYRUN-NO-TOKEN"
    } else {
        throw "没有 token。建一个 $TokenFile，或先 `git push` 一次让凭据进管理器。"
    }
}
if ($token -notmatch '^(ghp_|github_pat_|gho_)') {
    Write-Host "[!] token 前缀看起来不像 GitHub token，继续但可能失败" -ForegroundColor Yellow
}

# ---- 附件 ----
if (-not $Apk) {
    $cand = Get-ChildItem (Join-Path $repoRoot "dist") -Filter "liuyao-*.apk" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (-not $cand) { throw "dist/ 里没有 liuyao-*.apk。先 gradle :app:assembleRelease 再拷进来。" }
    $Apk = $cand.FullName
}
$apkName = Split-Path $Apk -Leaf
$sha = (Get-FileHash $Apk -Algorithm SHA256).Hash.ToLower()
$size = (Get-Item $Apk).Length

# ---- 发布说明 ----
$notesFile = Join-Path $repoRoot "docs\releases\$Tag.md"
$body = if (Test-Path $notesFile) {
    Get-Content $notesFile -Raw -Encoding UTF8
} else {
    "详见 docs/releases/$Tag.md"
}

$headers = @{
    "Authorization"        = "Bearer $token"
    "Accept"               = "application/vnd.github+json"
    "X-GitHub-Api-Version" = "2022-11-28"
    "User-Agent"           = "liuyao-publish"
}
$common = @{ Proxy = $Proxy; TimeoutSec = 120 }

Write-Host ""
Write-Host "仓库   : $Repo"
Write-Host "标签   : $Tag"
Write-Host "附件   : $apkName  ($size bytes)"
Write-Host "sha256 : $sha"
Write-Host "说明   : $notesFile ($($body.Length) 字符)"
Write-Host ""

if ($DryRun) {
    Write-Host "--- DryRun，不发送 ---" -ForegroundColor Yellow
    return
}

# ---- 1. 建 release（已存在则复用）----
# 两个坑都在这里：
#   · -Body 传 byte[] 而不给 -ContentType，PS 会按 form-urlencoded 发 → 422 Not Found/Validation
#   · 用 Set-Content -Encoding utf8 落盘再 -InFile，PS 5.1 会加 BOM → 400 Problems parsing JSON
# 所以：直接传字符串 + 显式 charset=utf-8，不落盘。
$payload = @{
    tag_name   = $Tag
    name       = $Tag
    body       = $body
    draft      = $false
    prerelease = $false
} | ConvertTo-Json -Depth 3 -Compress

$release = $null
try {
    $release = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$Repo/releases" `
        -Headers $headers -ContentType "application/json; charset=utf-8" -Body $payload @common
    Write-Host "[ok] 新建 release: $($release.html_url)" -ForegroundColor Green
} catch {
    $code = $null
    if ($_.Exception.Response) { $code = [int]$_.Exception.Response.StatusCode }
    if ($code -eq 422) {
        Write-Host "[i] release 已存在，复用" -ForegroundColor Yellow
        $release = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/tags/$Tag" -Headers $headers @common
    } else {
        throw
    }
}

# ---- 2. 上传附件 ----
$existing = @($release.assets | Where-Object { $_.name -eq $apkName })
if ($existing.Count -gt 0) {
    Write-Host "[i] 附件已存在，先删旧的" -ForegroundColor Yellow
    Invoke-RestMethod -Method Delete -Uri "https://api.github.com/repos/$Repo/releases/assets/$($existing[0].id)" -Headers $headers @common | Out-Null
}

$uploadHeaders = @{
    "Authorization" = "Bearer $token"
    "Accept"        = "application/vnd.github+json"
    "User-Agent"    = "liuyao-publish"
}
$uploadOpts = @{ Proxy = $Proxy; TimeoutSec = 300 }
$asset = Invoke-RestMethod -Method Post -Headers $uploadHeaders `
    -ContentType "application/vnd.android.package-archive" `
    -Uri "https://uploads.github.com/repos/$Repo/releases/$($release.id)/assets?name=$apkName" `
    -InFile $Apk @uploadOpts

Write-Host "[ok] 已上传: $($asset.browser_download_url)" -ForegroundColor Green
Write-Host "     大小 $($asset.size) bytes" -ForegroundColor Green
Write-Host ""
Write-Host "Release 页面: $($release.html_url)" -ForegroundColor Cyan
