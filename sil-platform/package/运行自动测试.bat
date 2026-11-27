@echo off
cd /d "%~dp0"
"%~dp0bin\sil.exe" --test
echo.
echo results\test_summary.txt
pause
