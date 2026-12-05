@echo off
rem Start jacg-server in compat mode (compatibility analysis, -Xmx6g)
call "%~dp0start.bat" compat %*
exit /b %errorlevel%