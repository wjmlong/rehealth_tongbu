"""Run the packaged Gateway with the deployment route definitions and a loopback Jeecg stand-in."""
import json
import os
from pathlib import Path
import socket
import subprocess
import tempfile
from threading import Thread
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import URLError
from urllib.request import Request, urlopen

import yaml


class Backend(BaseHTTPRequestHandler):
    def do_POST(self):
        self.rfile.read(int(self.headers.get("Content-Length", "0")))
        time.sleep(62)
        self.do_GET()

    def do_GET(self):
        body = self.path.encode()
        self.send_response(200)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


def main():
    routes = json.loads(Path("backend/deploy/rehealth/gateway/rehealth-routes.json").read_text())
    jar = next(Path("backend/jeecg-boot/jeecg-server-cloud/jeecg-cloud-gateway/target").glob("*.jar"))
    with tempfile.TemporaryDirectory() as folder, ThreadingHTTPServer(("127.0.0.1", 0), Backend) as backend:
        Thread(target=backend.serve_forever, daemon=True).start()
        with socket.socket() as ephemeral:
            ephemeral.bind(("127.0.0.1", 0))
            port = ephemeral.getsockname()[1]
        local = f"http://127.0.0.1:{port}/jeecg-boot"
        path = Path(folder, "gateway.yml")
        path.write_text(yaml.safe_dump({
            "server": {"address": "127.0.0.1", "port": port},
            "spring.data.redis.host": "127.0.0.1",
            "spring.data.redis.port": int(os.environ["QA_REDIS_PORT"]),
            "spring.application.name": "photo-fixture",
            "jeecg.route.config.data-type": "yml",
            "spring.cloud.nacos.config.enabled": False,
            "spring.cloud.nacos.config.import-check.enabled": False,
            "spring.cloud.nacos.discovery.enabled": False,
            "spring.cloud.nacos.discovery.server-addr": "127.0.0.1:1",
            "spring.cloud.sentinel.enabled": False,
            "spring.cloud.discovery.client.simple.instances.jeecg-system": [{"uri": f"http://127.0.0.1:{backend.server_port}"}],
            "spring.cloud.gateway.server.webflux.routes": routes,
        }))
        with tempfile.TemporaryFile() as log:
            proc = subprocess.Popen(["java", "-Xmx400m", "-jar", str(jar), f"--spring.config.location=file:{path}"],
                                    stdout=log, stderr=log)
            try:
                for _ in range(60):
                    try:
                        with urlopen(local + "/rehealth/mobile/health", timeout=2) as r:
                            assert r.read().decode() == "/rehealth/mobile/health"
                        break
                    except URLError:
                        if proc.poll() is not None:
                            log.seek(0)
                            raise RuntimeError(log.read().decode(errors="replace")[-3800:])
                        time.sleep(0.5)
                else:
                    raise RuntimeError("Ordinary route unavailable")
                target = "/rehealth/mobile/behavior-records/analyze-photo"
                start = time.monotonic()
                with urlopen(Request(local + target, data=b"fixture"), timeout=90) as reply:
                    assert reply.status == 200 and reply.read().decode() == target
                print(f"Gateway ordinary GET 200; photo POST 200 in {time.monotonic() - start:.2f}s")
            finally:
                proc.terminate()
                proc.wait(timeout=25)
                backend.shutdown()


if __name__ == "__main__":
    main()
