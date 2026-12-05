#!/bin/sh
# Start jacg-server thin jar in analysis mode (default)
BASE=$(cd "$(dirname "$0")" && pwd)
exec "$BASE/start_thin.sh" analysis "$@"