#Requires -Version 5.1
<#
    跑离线探针。首次会自动编译 Probe.java。

    用法：
        .\probe.ps1                                  # 默认 D:\liuyao-data
        .\probe.ps1 -Root "E:\data\liuyao" -Csv out.csv
#>
param(
    [string]$Root = "$env:USERPROFILE\liuyao-data",
    [string]$Csv = ""
)

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$repo = Resolve-Path (Join-Path $here "..\..") | Select-Object -ExpandProperty Path

$jdk = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin" } else { "" }
$java = if ($jdk -and (Test-Path (Join-Path $jdk "java.exe"))) { Join-Path $jdk "java.exe" } else { "java" }
$javac = if ($jdk -and (Test-Path (Join-Path $jdk "javac.exe"))) { Join-Path $jdk "javac.exe" } else { "javac" }

$lib = Join-Path $env:USERPROFILE ".gradle\caches\modules-2\files-2.1\org.jetbrains.kotlin\kotlin-stdlib"
$stdJar = Get-ChildItem $lib -Recurse -Filter "kotlin-stdlib-*.jar" -ErrorAction SilentlyContinue |
    Where-Object { $_.Name -notmatch "sources|javadoc|jdk|common" } |
    Sort-Object { [version]($_.Name -replace '^kotlin-stdlib-|\.jar$', '') } -Descending |
    Select-Object -First 1
if (-not $stdJar) { throw "找不到 kotlin-stdlib.jar（$lib）。先让 Gradle 成功构建一次 core。" }

$classes = Join-Path $repo "core\build\classes\kotlin\main"
if (-not (Test-Path $classes)) { throw "找不到已编译的 core（$classes）。先在 Android Studio 里构建一次。" }

$out = Join-Path $repo "build\sweep"
New-Item -ItemType Directory -Force $out | Out-Null
$probeSrc = Join-Path $here "Probe.java"
$probeCls = Join-Path $out "Probe.class"

$needBuild = -not (Test-Path $probeCls)
if (-not $needBuild) {
    $needBuild = (Get-Item $probeSrc).LastWriteTime -gt (Get-Item $probeCls).LastWriteTime
}
if ($needBuild) {
    Write-Host "[build] 编译 Probe.java ..." -ForegroundColor DarkGray
    & $javac -cp "$classes;$($stdJar.FullName)" -d $out $probeSrc
    if ($LASTEXITCODE -ne 0) { throw "Probe.java 编译失败" }
}

$cp = "$classes;$($stdJar.FullName);$out"
$argv = @("-Xmx2g", "-Dstdout.encoding=UTF-8", "-cp", $cp, "Probe", $Root)
$cond = Join-Path $Root "conditions.txt"
if (Test-Path $cond) { $argv += $cond }

if ($Csv) {
    & $java @argv | Out-File -FilePath $Csv -Encoding utf8
    Write-Host "[ok] 写入 $Csv" -ForegroundColor Green
} else {
    & $java @argv
}
