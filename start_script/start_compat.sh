#!/bin/sh
# Start jacg-server in compat mode (compatibility analysis)
BASE=$(cd "$(dirname "$0")" && pwd)
exec "$BASE/start.sh" compat "$@"