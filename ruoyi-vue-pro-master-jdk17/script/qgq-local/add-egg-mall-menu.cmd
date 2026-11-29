@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0initialize-ticket-schema.ps1" -RegisterEggMallMenu
if errorlevel 1 (
  echo Menu installation failed. Please keep this window open to inspect the error above.
  pause
  exit /b 1
)
echo Egg mall menu installed. Sign out of the admin and sign in again to refresh menus.
pause
