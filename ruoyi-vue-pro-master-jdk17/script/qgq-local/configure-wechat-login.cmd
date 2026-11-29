@echo off
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0configure-wechat-login.ps1"
if errorlevel 1 echo Configuration or startup failed. Review the error above.
pause
