@echo off
cd /d "%~dp0"
call gradlew.bat build
if errorlevel 1 (echo. & echo Build fehlgeschlagen, bitte Fehlermeldung kopieren. & pause & exit /b 1)
start "" "build\libs"
pause
