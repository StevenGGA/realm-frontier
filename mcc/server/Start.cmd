@echo off
setlocal
cd /d "%~dp0"
java Setup.java preflight
if errorlevel 1 goto failed
java @user_jvm_args.txt @libraries/net/neoforged/neoforge/21.1.262/win_args.txt nogui
if errorlevel 1 goto failed
exit /b 0
:failed
if not defined HARBOR_NO_PAUSE pause
exit /b 1
