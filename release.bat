@echo off
setlocal
rem === Hier den Pfad zu deinem Otix-Ordner eintragen ===
set "OTIX_DIR=D:\CODING_HUB\Minecraft\Fabric\Otix-26.3"
rem Liegt die .bat selbst im Otix-Ordner, wird dieser genommen
if exist "%~dp0gradle.properties" set "OTIX_DIR=%~dp0"
cd /d "%OTIX_DIR%" 2>nul || (set "MSG=Ordner nicht gefunden: %OTIX_DIR%" & goto fail)
if not exist gradlew.bat (set "MSG=Kein gradlew.bat in %OTIX_DIR%" & goto fail)
set "RELEASE_REPO=Majotix/otix-releases"

set "VERSION="
for /f "tokens=2 delims==" %%v in ('findstr /b /c:"version=" gradle.properties') do set "VERSION=%%v"
set "VERSION=%VERSION: =%"
if not defined VERSION (set "MSG=Keine Version in gradle.properties gefunden." & goto fail)
set "JAR=build\libs\otix-%VERSION%.jar"

where git >nul 2>&1 || (set "MSG=git ist nicht installiert." & goto fail)
where gh >nul 2>&1 || (set "MSG=GitHub CLI fehlt: https://cli.github.com" & goto fail)
gh auth status >nul 2>&1 || (set "MSG=Bitte einmal 'gh auth login' ausfuehren." & goto fail)
git rev-parse --is-inside-work-tree >nul 2>&1 || (set "MSG=Dieser Ordner ist kein Git-Repo." & goto fail)
gh release view v%VERSION% --repo %RELEASE_REPO% >nul 2>&1 && (set "MSG=v%VERSION% gibt es schon. Erhoehe die Version in gradle.properties." & goto fail)

echo === Build %VERSION% ===
call gradlew.bat clean build
if errorlevel 1 (set "MSG=Build fehlgeschlagen, nichts wurde hochgeladen." & goto fail)
if not exist "%JAR%" (set "MSG=%JAR% wurde nicht gefunden." & goto fail)

echo === Commit und Push ===
git add -A
if errorlevel 1 (set "MSG=git add fehlgeschlagen." & goto fail)
git diff --cached --quiet
if errorlevel 1 git commit -m "Otix %VERSION%"
if errorlevel 1 (set "MSG=Commit fehlgeschlagen." & goto fail)
git push
if errorlevel 1 (set "MSG=Push fehlgeschlagen." & goto fail)

echo === Release ===
gh release create v%VERSION% "%JAR%" --repo %RELEASE_REPO% --title "Otix %VERSION%" --notes "Otix %VERSION%"
if errorlevel 1 (set "MSG=Release fehlgeschlagen." & goto fail)

echo.
echo Fertig: Otix %VERSION% ist veroeffentlicht.
pause
exit /b 0

:fail
echo.
echo FEHLER: %MSG%
pause
exit /b 1
