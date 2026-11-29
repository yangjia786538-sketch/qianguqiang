@echo off
setlocal
set "QGQ_LAUNCH_LOG=%~dp0..\..\..\local-run\simulated-payment-launch.log"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0restart-simulated-payment.ps1" > "%QGQ_LAUNCH_LOG%" 2>&1
set "QGQ_LAUNCH_EXIT=%ERRORLEVEL%"
type "%QGQ_LAUNCH_LOG%"
if not "%QGQ_LAUNCH_EXIT%"=="0" (
  echo Could not enable simulation. The complete error is saved in:
  echo %QGQ_LAUNCH_LOG%
  pause
  exit /b 1
)
echo Simulated payment enabled. Refresh the admin page. No real payment will be charged.
pause
