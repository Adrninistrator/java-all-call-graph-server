@echo off
rem 控制台使用UTF-8代码页，与JVM的file.encoding保持一致，避免中文日志乱码
chcp 65001 >nul
setlocal enabledelayedexpansion

set APP_NAME=java-all-call-graph-server
set OUTPUT_ROOT_PATH=.

set SCRIPT_DIR=%~dp0
cd /d "%SCRIPT_DIR%"

set JAR_FILE=
for %%f in ("%APP_NAME%*.jar") do (
    if not "%%f"=="%APP_NAME%-sources.jar" (
        if not "%%f"=="%APP_NAME%-javadoc.jar" (
            set JAR_FILE=%%f
        )
    )
)

if "%JAR_FILE%"=="" (
    echo Error: JAR file not found: %APP_NAME%
    echo Please copy this bat script to the directory containing the jar file
    pause
    exit /b 1
)

echo Using JAR file: %JAR_FILE%

rem 启动模式：analysis=常规分析，compat=兼容性分析
rem 用法：start.bat compat   或   set JACG_SERVER_MODE=compat 后执行 start.bat
set SERVER_MODE=%~1
if "%SERVER_MODE%"=="" set SERVER_MODE=%JACG_SERVER_MODE%
if "%SERVER_MODE%"=="" set SERVER_MODE=analysis
echo 启动模式: %SERVER_MODE%

set JVM_OPTS=-Xms512m -Xmx2048m
rem 兼容性分析使用内存索引/紧凑 H2，291 jar 建议 6GB 堆（大项目 8–12GB）
if /i "%SERVER_MODE%"=="compat" set JVM_OPTS=-Xms512m -Xmx6144m
rem 固定为UTF-8，避免Windows下JDK默认编码GBK导致日志文件编码不一致
set ENCODING_OPTS=-Dfile.encoding=UTF-8

set CONF_DIR=%SCRIPT_DIR%conf

if not exist "%CONF_DIR%" (
    echo Warning: Config directory not found: %CONF_DIR%
)

:run
echo.
echo ============================================================
echo Starting %APP_NAME%
echo ============================================================
echo.

rem relace / to \
set CONF_DIR_URI=%CONF_DIR:\=/%

rem conf 目录存在时才使用外部配置覆盖（jar 内已包含默认 application.yml/log4j2.xml）
set CONF_ARGS=
if exist "%CONF_DIR%\application.yml" set CONF_ARGS=%CONF_ARGS% -Dspring.config.additional-location="file:%CONF_DIR_URI%/"
if exist "%CONF_DIR%\log4j2.xml" set CONF_ARGS=%CONF_ARGS% -Dlog4j2.configurationFile="%CONF_DIR%\log4j2.xml"

java %JVM_OPTS% %ENCODING_OPTS% -Dserver.mode=%SERVER_MODE% -Djacgserver.output.root.path="%OUTPUT_ROOT_PATH%" %CONF_ARGS% -jar "%JAR_FILE%"

pause
