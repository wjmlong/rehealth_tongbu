#!/usr/bin/env bash
set -euo pipefail

echo "=== ReHealth 190 Container Status ==="
docker compose -f /home/lab/apps/rehealth/docker-compose.190.yml --env-file /home/lab/apps/rehealth/.env ps

echo ""
echo "=== Internal & LAN Probes ==="
check_url() {
  local name="$1"
  local url="$2"
  local code
  code="$(curl -sS -o /dev/null -w '%{http_code}' --max-time 6 "$url" || echo 'ERR')"
  printf "%-24s %-55s -> HTTP %s\n" "$name" "$url" "$code"
}

check_url "edge-healthz"       "http://127.0.0.1:18085/healthz"
check_url "jeecg-mobile"       "http://127.0.0.1:18085/jeecg-boot/rehealth/mobile/health"
check_url "website-health"     "http://127.0.0.1:18086/health"
check_url "public-https"       "https://rehealth.youngjimmy.store/jeecg-boot/rehealth/mobile/health"

echo ""
echo "=== Internal Container Deep Probes ==="
docker exec rehealth-model-service python -c "import urllib.request; print('model-service /ready:', urllib.request.urlopen('http://127.0.0.1:8000/ready', timeout=4).read().decode())"
docker exec rehealth-pias python -c "import urllib.request; print('pias /health/readiness:', urllib.request.urlopen('http://127.0.0.1:8010/health/readiness', timeout=4).read().decode())"
docker exec rehealth-device-service curl -fsS http://127.0.0.1:8091/actuator/health; echo ""

echo ""
echo "=== FRPC Tunnel Status ==="
systemctl is-active frpc
journalctl -u frpc -n 8 --no-pager 2>/dev/null || true
