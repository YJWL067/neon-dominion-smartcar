# 编译（如有需要）并运行全部自动测试场景，结果写入 results\test_summary.txt。
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here
& (Join-Path $here 'build.ps1')
& (Join-Path $here 'build\sil.exe') --test
$code = $LASTEXITCODE
Write-Host ''
Write-Host "结果：$here\results\test_summary.txt"
exit $code
