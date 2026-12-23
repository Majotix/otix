@echo off
setlocal
powershell.exe -NoProfile -File "%~dp0release.ps1"
set "result=%errorlevel%"
echo.
if not "%result%"=="0" echo Release failed. See the error above.
pause
exit /b %result%
