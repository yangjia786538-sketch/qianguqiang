@echo off
setlocal
echo Starting QGQ local test services. This can take about a minute.
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0start-test.ps1"
if errorlevel 1 (
  echo Startup failed. The exact error is shown above.
  pause
  exit /b 1
)
echo Admin: http://127.0.0.1:5173/tickets
echo Miniapp preview: http://127.0.0.1:5178/
pause
