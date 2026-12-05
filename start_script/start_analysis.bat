@echo off
rem Start jacg-server in analysis mode (default)
call "%~dp0start.bat" analysis %*
exit /b %errorlevel%