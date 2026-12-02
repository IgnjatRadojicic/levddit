#!/bin/sh
set -eu

moto_server -H 0.0.0.0 &
moto_pid=$!

cleanup() {
  kill "$moto_pid" 2>/dev/null || true
}
trap cleanup INT TERM

python /opt/init-sqs.py
python /opt/init-ses.py
wait "$moto_pid"
