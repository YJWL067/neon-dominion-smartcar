# 启动演示平台：固件或仿真代码有更新时先编译，然后启动 sil.exe 并打开浏览器。
# 双击“启动演示平台.bat”即可。
$ErrorActionPreference = 'Stop'
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here
# 固件源码：原仓库（tools\SmartCarSIL 在固件仓库里）、GitHub 仓库（..\firmware）或参赛材料包（..\车载固件）
$repo = @('..\..', '..\firmware', '..\车载固件') | ForEach-Object { Join-Path $here $_ } |
    Where-Object { Test-Path (Join-Path $_ 'SmartCarMain\SmartCarMain.ino') } | Select-Object -First 1
if (-not $repo) { throw '找不到固件源码（SmartCarMain、GpsImuNode）' }
$repo = Resolve-Path $repo
$outputs = @('build\sil.exe', 'build\main_board.dll', 'build\node_board.dll')
$sources = @()
foreach ($dir in @((Join-Path $repo 'SmartCarMain'), (Join-Path $repo 'GpsImuNode'), 'hal', 'host', 'config')) {
  $sources += Get-ChildItem $dir -Recurse -File -Include *.ino, *.cpp, *.h
}
$stale = $false
foreach ($o in $outputs) { if (-not (Test-Path $o)) { $stale = $true } }
if (-not $stale) {
  $built = ($outputs | ForEach-Object { (Get-Item $_).LastWriteTime } | Measure-Object -Minimum).Minimum
  $stale = [bool]($sources | Where-Object { $_.LastWriteTime -gt $built })
}
if ($stale) { & (Join-Path $here 'build.ps1') }
Get-Process sil -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Process -FilePath (Join-Path $here 'build\sil.exe') -WorkingDirectory $here
Start-Sleep -Seconds 1
Start-Process 'http://127.0.0.1:8090'
