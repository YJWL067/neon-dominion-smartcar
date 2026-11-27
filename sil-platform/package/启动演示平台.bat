@echo off
cd /d "%~dp0"
taskkill /im sil.exe /f >nul 2>nul
start "" cmd /c "timeout /t 2 /nobreak >nul & start http://127.0.0.1:8090"
"%~dp0bin\sil.exe"
if errorlevel 1 pause
