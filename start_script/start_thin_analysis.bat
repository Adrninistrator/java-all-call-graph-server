@echo off
rem Start jacg-server thin jar in analysis mode (default)
call "%~dp0start_thin.bat" analysis %*
exit /b %errorlevel%