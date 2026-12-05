#!/bin/bash

APP_NAME="java-all-call-graph-server"
OUTPUT_ROOT_PATH="."

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$SCRIPT_DIR"

JAR_FILE=""
for f in ${APP_NAME}*.jar; do
    if [ -f "$f" ]; then
        case "$f" in
            *-sources.jar|*-javadoc.jar) continue ;;
        esac
        JAR_FILE="$f"
        break
    fi
done

if [ -z "$JAR_FILE" ]; then
    echo "Error: JAR file not found: ${APP_NAME}"
    echo "Please copy this shell script to the directory containing the jar file"
    read -p "Press Enter to continue..."
    exit 1
fi

echo "Using JAR file: ${JAR_FILE}"

# 启动模式：analysis=常规分析，compat=兼容性分析
# 用法：./start.sh compat   或   JACG_SERVER_MODE=compat ./start.sh
SERVER_MODE="${1:-${JACG_SERVER_MODE:-analysis}}"
echo "启动模式: ${SERVER_MODE}"

JVM_OPTS="-Xms512m -Xmx2048m"
if [ "${SERVER_MODE}" = "compat" ]; then
    JVM_OPTS="-Xms512m -Xmx6144m"
fi
# 固定为UTF-8，避免JDK默认编码不是UTF-8时日志文件编码不一致
ENCODING_OPTS="-Dfile.encoding=UTF-8"

CONF_DIR="${SCRIPT_DIR}/conf"

# Windows（Git Bash/MSYS）下转换为 Windows 路径，供 Spring 的 file: 位置使用；Linux 下保持不变
CONF_DIR_URI="${CONF_DIR}"
if command -v cygpath >/dev/null 2>&1; then
    CONF_DIR_URI="$(cygpath -m "${CONF_DIR}")"
fi

if [ ! -d "$CONF_DIR" ]; then
    echo "Warning: Config directory not found: ${CONF_DIR}"
fi

# run
echo ""
echo "============================================================"
echo "Starting ${APP_NAME}"
echo "============================================================"
echo ""

# conf 目录存在时才使用外部配置覆盖（jar 内已包含默认 application.yml/log4j2.xml）
CONF_ARGS=""
if [ -f "${CONF_DIR}/application.yml" ]; then
    CONF_ARGS="${CONF_ARGS} -Dspring.config.additional-location=file:${CONF_DIR_URI}/"
fi
if [ -f "${CONF_DIR}/log4j2.xml" ]; then
    CONF_ARGS="${CONF_ARGS} -Dlog4j2.configurationFile=${CONF_DIR_URI}/log4j2.xml"
fi

java ${JVM_OPTS} ${ENCODING_OPTS} -Dserver.mode=${SERVER_MODE} -Djacgserver.output.root.path="${OUTPUT_ROOT_PATH}" ${CONF_ARGS} -jar "${JAR_FILE}"
