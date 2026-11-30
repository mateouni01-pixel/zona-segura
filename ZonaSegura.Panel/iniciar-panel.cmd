@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0iniciar-panel.ps1" %*
set "zonaExitCode=%errorlevel%"
echo.
pause
exit /b %zonaExitCode%
