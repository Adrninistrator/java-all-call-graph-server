#!/bin/sh
# Start jacg-server thin jar in compat mode (compatibility analysis)
BASE=$(cd "$(dirname "$0")" && pwd)
exec "$BASE/start_thin.sh" compat "$@"