@echo off
rem Start jacg-server thin jar in compat mode (compatibility analysis)
call "%~dp0start_thin.bat" compat %*
exit /b %errorlevel%