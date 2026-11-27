#!/usr/bin/env bash
set -euo pipefail

# ReHealth dev tunnel: expose local jeecg-boot (127.0.0.1:8080) to the ECS jump host
# via an SSH reverse tunnel over port 22 (no extra security-group rules needed).
#
# Usage: tools/dev-tunnel/start_tunnel.sh [KEY_PATH] [DEST] [REMOTE_PORT] [LOCAL_PORT]

KEY_PATH="${1:-$HOME/.ssh/rehealth.pem}"
DEST="${2:-root@47.80.30.228}"
REMOTE_PORT="${3:-18080}"
LOCAL_PORT="${4:-8080}"

if [[ ! -f "${KEY_PATH}" ]]; then
  echo "KEY_NOT_FOUND: ${KEY_PATH}"
  exit 1
fi

chmod 600 "${KEY_PATH}"

FORWARD_SPEC="127.0.0.1:${REMOTE_PORT}:127.0.0.1:${LOCAL_PORT}"
PATTERN="127\\.0\\.0\\.1:${REMOTE_PORT}:127\\.0\\.0\\.1:${LOCAL_PORT}"

if pgrep -f "${PATTERN}" >/dev/null 2>&1; then
  pkill -f "${PATTERN}" || true
  sleep 1
  echo "killed old tunnel matching ${FORWARD_SPEC}"
fi

ssh -f -N \
  -i "${KEY_PATH}" \
  -o StrictHostKeyChecking=no \
  -o ServerAliveInterval=30 \
  -o ServerAliveCountMax=3 \
  -o ExitOnForwardFailure=yes \
  -R "${FORWARD_SPEC}" \
  "${DEST}"

sleep 1
TUNNEL_PID="$(pgrep -f "${PATTERN}" | head -n 1 || true)"
if [[ -z "${TUNNEL_PID}" ]]; then
  echo "TUNNEL_FAILED"
  exit 1
fi

echo "TUNNEL_PID=${TUNNEL_PID} ALIVE=true (${FORWARD_SPEC} -> ${DEST})"
