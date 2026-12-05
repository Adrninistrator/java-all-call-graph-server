@echo off
rem Thin jar launcher. Dependencies must be downloaded into lib by Gradle.
rem Internal launcher; prefer start_thin_analysis.bat / start_thin_compat.bat.
rem Usage: start_thin.bat [analysis^|compat] [port]   (default: analysis)
chcp 65001 >nul
setlocal
set BASE=%~dp0
cd /d "%BASE%"
set MODE=%~1
if "%MODE%"=="" set MODE=analysis
set PORT=%~2
if "%PORT%"=="" set PORT=34567
if /i "%MODE%"=="compat" (set HEAP=6g) else (set HEAP=2g)

set SPRING_OPTS=
if exist "%BASE%conf\application.yml" set SPRING_OPTS=-Dspring.config.additional-location=optional:file:./conf/
set LOG4J_OPTS=
if exist "%BASE%conf\log4j2.xml" set LOG4J_OPTS=-Dlog4j2.configurationFile=./conf/log4j2.xml

if not exist "%BASE%lib" (
  echo Error: lib directory not found. Let Gradle copy dependencies into lib first.
  pause
  exit /b 1
)

java -Xms512m -Xmx%HEAP% ^
  -Dserver.mode=%MODE% ^
  -Djacgserver.output.root.path=%BASE%data ^
  -Djacgserver.browser.open-on-startup=false ^
  -Dfile.encoding=UTF-8 ^
  %SPRING_OPTS% %LOG4J_OPTS% ^
  -cp "%BASE%lib\*" ^
  com.github.adrninistrator.jacgserver.JacgServerApplication ^
  --server.port=%PORT%
