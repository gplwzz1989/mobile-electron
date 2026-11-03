param(
  [ValidateSet('dev', 'test', 'prod')][string]$Environment = 'prod',
  [string]$AppUrl,
  [switch]$SkipBuild,
  [switch]$SkipApk
)

$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

Write-Host ">>> 正在执行 Mobile Electron 环境打包 [$Environment]..." -ForegroundColor Cyan

$nodeArgs = @(
  (Join-Path $PSScriptRoot 'package-mobile.js'),
  '--env', $Environment
)

if ($AppUrl) {
  $nodeArgs += @('--url', $AppUrl)
}
if ($SkipBuild) {
  $nodeArgs += '--skip-build'
}
if ($SkipApk) {
  $nodeArgs += '--skip-apk'
}

& node $nodeArgs
if ($LASTEXITCODE -ne 0) {
  throw "Mobile Electron 打包失败，退出码: $LASTEXITCODE"
}
