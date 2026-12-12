#Requires -Version 5.1
<#
    管理设备上的会话数据。

    这个 app **只保存一份** `files/session.json` 和当前这一卦的轨迹——它不存历史。
    历史是本仓库 `docs/data/` 里那份 43 卦存档（由 `docs/experiments/pull.ps1`
    逐次导出累积而成）。所以这里没有"装回 43 卦"这种操作。

    用法：
        .\device.ps1 -Verify    # 报告设备上有什么，并给出 session.json 的 md5
        .\device.ps1 -Clear     # 清空（数据已在存档里，清空前务必先 -Verify）

    导出新卦用 `docs/experiments/pull.ps1`，不要用这个脚本。
#>
param(
    [switch]$Verify,
    [switch]$Clear,
    [string]$Package = "com.liuyao.demo",
    [string]$Serial = ""
)

$ErrorActionPreference = "Stop"

function Find-Adb {
    if ($env:ANDROID_HOME) {
        $p = Join-Path $env:ANDROID_HOME "platform-tools\adb.exe"
        if (Test-Path $p) { return $p }
    }
    $p = Join-Path $env:LOCALAPPDATA "Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $p) { return $p }
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    throw "找不到 adb。设置 ANDROID_HOME 或把 platform-tools 加进 PATH。"
}

$adb = Find-Adb
$dev = if ($Serial) { @("-s", $Serial) } else { @() }

function Sh([string]$cmd) {
    $r = & $adb @dev shell "run-as $Package sh -c '$cmd'" 2>&1
    if ($LASTEXITCODE -ne 0) { throw "run-as 失败：装的包必须是 debuggable。输出：$r" }
    return "$r".Trim()
}

if ($Clear) {
    Write-Host "[!] 即将删除设备上的 session.json 与全部轨迹。" -ForegroundColor Yellow
    Write-Host "    先跑 -Verify，确认这一卦已在 docs/data/sessions/ 里。" -ForegroundColor Yellow
    Sh "rm -f files/session.json" | Out-Null
    Sh "rm -rf files/traces" | Out-Null
    $left = Sh "test -f files/session.json && echo yes || echo no"
    if ($left -ne "no") { throw "清空失败：session.json 仍在。" }
    Write-Host "[ok] 已清空。app 下次起卦会从零开始。" -ForegroundColor Green
    return
}

# 默认就是 Verify
$has = Sh "test -f files/session.json && echo yes || echo no"
$cnt = Sh "ls -1 files/traces 2>/dev/null | wc -l"
$cnt = ("$cnt" -replace '\D', '')
Write-Host ""
Write-Host "files/session.json : $has"
Write-Host "files/traces/      : $cnt 个文件（含 manifest.json）"
if ($has -eq "yes") {
    Write-Host "session.json md5   : $(Sh 'md5sum files/session.json')"
    Write-Host ""
    Write-Host "确认它已导出过（任一行匹配就说明在存档里）：" -ForegroundColor Yellow
    Write-Host '  Get-ChildItem docs\data\sessions\*.json | ForEach-Object {' -ForegroundColor DarkGray
    Write-Host "      '{0}  {1}' -f (Get-FileHash `$_ -Algorithm MD5).Hash.ToLower(), `$_.Name }" -ForegroundColor DarkGray
}
