#!/bin/sh
# Thin jar launcher. Dependencies must be downloaded into lib by Gradle.
# Internal launcher; prefer start_thin_analysis.sh / start_thin_compat.sh.
# Usage: ./start_thin.sh [analysis|compat] [port]   (default: analysis)
BASE=$(cd "$(dirname "$0")" && pwd)
cd "$BASE" || exit 1
MODE=${1:-analysis}
PORT=${2:-34567}

if [ "$MODE" = "compat" ]; then
  HEAP=6g
else
  HEAP=2g
fi

SPRING_OPTS=""
if [ -f "$BASE/conf/application.yml" ]; then
  SPRING_OPTS="-Dspring.config.additional-location=optional:file:./conf/"
fi
LOG4J_OPTS=""
if [ -f "$BASE/conf/log4j2.xml" ]; then
  LOG4J_OPTS="-Dlog4j2.configurationFile=./conf/log4j2.xml"
fi

if [ ! -d "$BASE/lib" ]; then
  echo "Error: lib directory not found. Let Gradle copy dependencies into lib first."
  exit 1
fi

exec java -Xms512m -Xmx"$HEAP" \
  -Dserver.mode="$MODE" \
  -Djacgserver.output.root.path="$BASE/data" \
  -Djacgserver.browser.open-on-startup=false \
  -Dfile.encoding=UTF-8 \
  $SPRING_OPTS $LOG4J_OPTS \
  -cp "$BASE/lib/*" \
  com.github.adrninistrator.jacgserver.JacgServerApplication \
  --server.port="$PORT"