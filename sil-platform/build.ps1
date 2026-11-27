# Builds the firmware-in-the-loop platform with MSVC:
#   build\main_board.dll       SmartCarMain sketch (unmodified) + hal\board_hal.cpp
#   build\main_board_auth.dll  same, with a demo HMAC control key (tests only)
#   build\node_board.dll       GpsImuNode sketch (unmodified) + hal\board_hal.cpp
#   build\sil.exe              host: scheduler, network, sensors, physics, web UI
# The firmware sources are copied to build\*_src first so the demo secrets in
# config\ replace the real *_secrets.h; nothing in SmartCarMain\ or GpsImuNode\
# is touched.
param([switch]$HostOnly)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here
# 固件源码：原仓库（tools\SmartCarSIL 在固件仓库里）、GitHub 仓库（..\firmware）或参赛材料包（..\车载固件）
$repo = @('..\..', '..\firmware', '..\车载固件') | ForEach-Object { Join-Path $here $_ } |
    Where-Object { Test-Path (Join-Path $_ 'SmartCarMain\SmartCarMain.ino') } | Select-Object -First 1
if (-not $repo) { throw '找不到固件源码（SmartCarMain、GpsImuNode）' }
$repo = Resolve-Path $repo
$mainFw = Join-Path $repo 'SmartCarMain'
$nodeFw = Join-Path $repo 'GpsImuNode'

$jsonCandidates = @(
  (Join-Path $env:USERPROFILE 'Documents\Arduino\libraries\ArduinoJson\src'),
  (Join-Path $env:USERPROFILE 'OneDrive\Documents\Arduino\libraries\ArduinoJson\src'),
  (Join-Path $here 'third_party\ArduinoJson\src')
)
$json = $jsonCandidates | Where-Object { Test-Path (Join-Path $_ 'ArduinoJson.h') } | Select-Object -First 1
if (-not $json) { throw '找不到 ArduinoJson（Arduino IDE 库管理器里安装 ArduinoJson 7.x）' }

$vswhere = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer\vswhere.exe"
$env:PATH = "${env:ProgramFiles(x86)}\Microsoft Visual Studio\Installer;$env:PATH"
$vs = & $vswhere -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath
$vcvars = Join-Path $vs 'VC\Auxiliary\Build\vcvars64.bat'
if (-not (Test-Path $vcvars)) { throw '找不到 MSVC（Visual Studio 生成工具）' }

New-Item -ItemType Directory -Force build, results | Out-Null

function Copy-Firmware($source, $target, $secrets) {
  if (Test-Path $target) { Remove-Item -Recurse -Force $target }
  New-Item -ItemType Directory -Force $target | Out-Null
  Get-ChildItem $source -File | Where-Object { $_.Extension -in '.ino', '.cpp', '.h' -and $_.Name -notlike '*_secrets*' } |
    ForEach-Object { Copy-Item $_.FullName $target }
  Copy-Item (Join-Path $here "config\$secrets") $target
}
Copy-Firmware $mainFw 'build\main_src' 'main_secrets.h'
Copy-Firmware $nodeFw 'build\node_src' 'node_secrets.h'

# Preview variant for the yaw-direction finding: same node sources with the
# z-axis rate negated so the integrated yaw is clockwise-positive like the GPS
# course. Only build\node_src_yawfix is patched; GpsImuNode\ stays untouched.
Copy-Firmware $nodeFw 'build\node_src_yawfix' 'node_secrets.h'
$fixFile = 'build\node_src_yawfix\node_sensors.cpp'
$fixOld = 'float correctedGz = gyro[2] - gyroBiasDps_[2];'
$fixNew = 'float correctedGz = gyroBiasDps_[2] - gyro[2];  // SIL preview: clockwise-positive yaw'
$fixText = [System.IO.File]::ReadAllText((Resolve-Path $fixFile))
$buildYawFix = $fixText.Contains($fixOld)
if ($buildYawFix) {
  [System.IO.File]::WriteAllText((Resolve-Path $fixFile), $fixText.Replace($fixOld, $fixNew), (New-Object System.Text.UTF8Encoding $false))
} else {
  Write-Host '副板源码已变化，跳过航向修正预览版'
}

$common = "/nologo /std:c++17 /O2 /EHsc /utf-8 /W3 /wd4244 /wd4267 /wd4305 /wd4996 /wd4018 /wd4805 /MT /D_CRT_SECURE_NO_WARNINGS /I hal /I `"$json`""

function Build-Board($name, $src, $ino, $defines) {
  $obj = "build\obj_$name\"
  New-Item -ItemType Directory -Force $obj | Out-Null
  $cpp = (Get-ChildItem $src -Filter *.cpp | ForEach-Object { "`"$($_.FullName)`"" }) -join ' '
  $cmd = "call `"$vcvars`" >nul && cl $common $defines /I `"$src`" /LD /Tp`"$src\$ino`" $cpp hal\board_hal.cpp /Fe:build\$name.dll /Fo:$obj /link /NOLOGO 2>&1"
  Write-Host "编译 $name …"
  cmd /c $cmd | Where-Object { $_ -match 'error|warning C4[0-9]{3}: .*(SmartCar|GpsImu|_src)' -or $_ -match 'fatal' }
  if ($LASTEXITCODE -ne 0) { throw "$name 编译失败" }
}

if (-not $HostOnly) {
Build-Board 'main_board' 'build\main_src' 'SmartCarMain.ino' ''
Build-Board 'main_board_auth' 'build\main_src' 'SmartCarMain.ino' '/DSIL_CONTROL_KEY=\"sil-demo-control-key-2026\"'
Build-Board 'node_board' 'build\node_src' 'GpsImuNode.ino' '/DARDUINO_USB_CDC_ON_BOOT=1'
if ($buildYawFix) { Build-Board 'node_board_yawfix' 'build\node_src_yawfix' 'GpsImuNode.ino' '/DARDUINO_USB_CDC_ON_BOOT=1' }
}

Write-Host '编译 sil.exe …'
New-Item -ItemType Directory -Force 'build\obj_host' | Out-Null
$hostCmd = "call `"$vcvars`" >nul && cl $common host\main.cpp host\host_core.cpp host\net.cpp host\devices.cpp host\ui.cpp host\tests.cpp /Fe:build\sil.exe /Fo:build\obj_host\ /link /NOLOGO ws2_32.lib winmm.lib 2>&1"
cmd /c $hostCmd | Where-Object { $_ -match 'error|fatal' }
if ($LASTEXITCODE -ne 0) { throw 'sil.exe 编译失败' }
Write-Host '编译完成'
