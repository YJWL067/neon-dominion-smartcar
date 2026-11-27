# 生成便携版：dist\NEON_DOMINION_固件仿真演示平台\ 和同名 .zip。
# 便携版只含编译好的 sil.exe、两块板的固件 DLL 和网页，不含源码和密钥，
# 拷到任何 64 位 Windows 10/11 上解压即可运行，无需安装开发工具。
param([switch]$NoBuild)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here
if (-not $NoBuild) { & (Join-Path $here 'build.ps1') }

$name = 'NEON_DOMINION_固件仿真演示平台'
$dist = Join-Path $here 'dist'
$stage = Join-Path $dist $name
$zip = Join-Path $dist "$name.zip"
if (Test-Path $stage) { Remove-Item -Recurse -Force $stage }
if (Test-Path $zip) { Remove-Item -Force $zip }
New-Item -ItemType Directory -Force (Join-Path $stage 'bin'), (Join-Path $stage 'web') | Out-Null

foreach ($f in 'sil.exe', 'main_board.dll', 'main_board_auth.dll', 'node_board.dll', 'node_board_yawfix.dll') {
  $src = Join-Path $here "build\$f"
  if (Test-Path $src) { Copy-Item $src (Join-Path $stage 'bin') }
}
Copy-Item (Join-Path $here 'web\*') (Join-Path $stage 'web') -Recurse
Get-ChildItem (Join-Path $here 'package') -File | ForEach-Object { Copy-Item $_.FullName $stage }

# UTF-8 entry names so the Chinese file names survive Windows Explorer's unzip.
Add-Type -AssemblyName System.IO.Compression.FileSystem
[System.IO.Compression.ZipFile]::CreateFromDirectory($stage, $zip,
  [System.IO.Compression.CompressionLevel]::Optimal, $true, [System.Text.Encoding]::UTF8)
$size = (Get-Item $zip).Length / 1MB
Write-Host ("便携版已生成：{0}（{1:N1} MB）" -f $zip, $size)
