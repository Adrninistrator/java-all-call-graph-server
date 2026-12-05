#!/bin/sh
# Start jacg-server in analysis mode (default)
BASE=$(cd "$(dirname "$0")" && pwd)
exec "$BASE/start.sh" analysis "$@"