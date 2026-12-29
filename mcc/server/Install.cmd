@echo off
setlocal
cd /d "%~dp0"
echo MCC 1.0 Alpha 1 - install server with JDK 21
java Setup.java install
set "result=%ERRORLEVEL%"
if not "%result%"=="0" echo Installation failed. Check java -version and the error above.
if not defined HARBOR_NO_PAUSE pause
exit /b %result%
