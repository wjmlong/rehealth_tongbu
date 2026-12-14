#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUNTIME_DIR="${SCRIPT_DIR}/.local-runtime"

for name in device-service jeecg pias model-service; do
  pid_file="${RUNTIME_DIR}/${name}.pid"
  if [[ ! -f "${pid_file}" ]]; then
    continue
  fi

  managed_pid="$(tr -d '[:space:]' < "${pid_file}")"
  if [[ -n "${managed_pid}" ]] && kill -0 "${managed_pid}" 2>/dev/null; then
    kill -TERM "${managed_pid}" 2>/dev/null || true
    for _ in $(seq 1 20); do
      if ! kill -0 "${managed_pid}" 2>/dev/null; then
        break
      fi
      sleep 0.5
    done
    if kill -0 "${managed_pid}" 2>/dev/null; then
      kill -KILL "${managed_pid}" 2>/dev/null || true
    fi
    echo "${name} stopped (PID ${managed_pid})."
  fi
  rm -f "${pid_file}"
done
