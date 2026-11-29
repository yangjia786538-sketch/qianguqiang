@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0start-local.ps1" -Restart -SkipInstall -SkipBackendBuild
if errorlevel 1 (
  echo Local startup failed. Please keep this window open to inspect the error above.
  pause
  exit /b 1
)
echo Local startup finished. Admin: http://127.0.0.1:5173/  Preview: http://127.0.0.1:5178/
pause
