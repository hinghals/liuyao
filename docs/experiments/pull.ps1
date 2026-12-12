#Requires -Version 5.1
<#
    起卦数据回收。每次起完一卦跑一次 Pull-Session；全部做完跑一次 Pull-Traces。

    用法（默认 D:\liuyao-data）：
        .\pull.ps1
        .\pull.ps1 -Root "E:\data\liuyao"
        .\pull.ps1 -What traces        # 只导轨迹

    前提：装的是 **debug** 包（run-as 只对 debuggable 生效）。
#>
param(
    [string]$Root = "$env:USERPROFILE\liuyao-data",
    [string]$Pkg = "com.liuyao.demo",
    [ValidateSet("session", "traces", "both")]
    [string]$What = "session"
)

$ErrorActionPreference = "Stop"

$sessions = Join-Path $Root "sessions"
$traces = Join-Path $Root "traces"
New-Item -ItemType Directory -Force -Path $sessions | Out-Null
New-Item -ItemType Directory -Force -Path $traces | Out-Null

function Test-Adb {
    if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
        throw "找不到 adb。把 platform-tools 加进 PATH，或用 Android Studio 的 Device Explorer 手动拖。"
    }
    $dev = (adb devices) -split "`n" | Where-Object { $_ -match "\tdevice$" }
    if (-not $dev) { throw "没有已连接的设备（adb devices 里没有 device 状态的行）。" }
}

function Pull-Session {
    $existing = @(Get-ChildItem $sessions -Filter "*.json" -ErrorAction SilentlyContinue)
    $dst = Join-Path $sessions ("s{0:d3}.json" -f ($existing.Count + 1))
    if (Test-Path $dst) { Remove-Item $dst -Force }

    # 用 cmd 做重定向：PowerShell 的 > 会按文本重新编码，json 里若有非 ASCII 会被改动。
    $null = cmd /c "adb exec-out run-as $Pkg cat files/session.json > `"$dst`""
    if (-not (Test-Path $dst)) { throw "导出失败：$dst 没生成。确认是 debug 包，且起过至少一卦。" }
    $size = (Get-Item $dst).Length
    if ($size -lt 20) { throw "导出内容太小（$size 字节），可能 run-as 被拒。先手动跑一次 adb exec-out run-as $Pkg cat files/session.json" }
    $head = (Get-Content $dst -TotalCount 1)
    Write-Host "[ok] $dst  $size bytes" -ForegroundColor Green
    Write-Host "     $($head.Substring(0, [Math]::Min(100, $head.Length)))"
}

function Pull-Traces {
    $tmp = Join-Path $env:TEMP ("liuyao-" + [guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Force -Path $tmp | Out-Null
    $tar = Join-Path $tmp "traces.tar"

    $null = cmd /c "adb exec-out run-as $Pkg tar cf - -C /data/data/$Pkg files/traces > `"$tar`""
    if (-not (Test-Path $tar)) { throw "导出轨迹失败。" }

    tar xf $tar -C $tmp
    $src = Join-Path $tmp "files\traces"
    if (-not (Test-Path $src)) { $src = Join-Path $tmp "traces" }
    if (-not (Test-Path $src)) { throw "tar 里没找到 traces 目录。" }

    $n = 0
    Get-ChildItem $src -Filter "*.lytr" | ForEach-Object {
        Copy-Item $_.FullName (Join-Path $traces $_.Name) -Force
        $n++
    }
    Remove-Item $tmp -Recurse -Force
    Write-Host "[ok] $n 条轨迹 -> $traces" -ForegroundColor Green
}

Test-Adb
switch ($What) {
    "session" { Pull-Session }
    "traces" { Pull-Traces }
    "both" { Pull-Session; Pull-Traces }
}
