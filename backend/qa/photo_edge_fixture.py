"""Exercise the real edge configuration with an isolated 62-second HTTP upstream."""
import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess
import time
from urllib.error import HTTPError
from urllib.request import Request, urlopen
from uuid import uuid4

PHOTO = "/rehealth/mobile/behavior-records/analyze-photo"
UPSTREAM = """
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import time
class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        if 'slow' in self.path:
            time.sleep(62)
        self.send_response(200)
        self.end_headers()
        self.wfile.write(self.path.encode())
ThreadingHTTPServer(('0.0.0.0', 9999), Handler).serve_forever()
"""


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True).strip()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", type=Path, default=Path("backend/deploy/rehealth/edge/nginx.conf"))
    parser.add_argument("--baseline", action="store_true")
    options = parser.parse_args()
    name = "photo-qa-" + uuid4().hex[:10]
    docker("network", "create", name)
    try:
        docker("run", "-d", "--name", name+"-up", "--network", name, "--network-alias", "gateway",
               "--network-alias", "admin-web", "python:3.12-slim-bookworm", "python", "-c", UPSTREAM)
        docker("create", "--name", name+"-edge", "--network", name, "-p", "127.0.0.1::8080",
               "nginx:1.28-alpine")
        docker("cp", str(options.config), name+"-edge:/etc/nginx/conf.d/default.conf")
        docker("start", name+"-edge")
        addr = docker("port", name+"-edge", "8080/tcp")
        def check(case):
            path, expected = case
            start = time.monotonic()
            req = Request("http://"+addr+path, method="POST", data=b"fixture")
            try:
                with urlopen(req, timeout=98) as response:
                    status, body = response.status, response.read().decode()
                assert body == path.replace("/jeecgboot/", "/jeecg-boot/")
            except HTTPError as error:
                status = error.code
            elapsed = time.monotonic() - start
            print(path, status, round(elapsed, 3), flush=True)
            assert status == expected
            if "slow" in path:
                assert elapsed > (60 if expected == 200 else 59)
        photo_status = 504 if options.baseline else 200
        with ThreadPoolExecutor() as pool:
            list(pool.map(check, [("/jeecg-boot"+PHOTO+"?slow", photo_status),
                                  ("/jeecgboot"+PHOTO+"?slow", photo_status),
                                  ("/jeecg-boot/ordinary?slow", 504), ("/jeecgboot/ordinary", 200)]))
    finally:
        subprocess.run(["docker", "rm", "-f", name+"-edge", name+"-up"], check=False)
        docker("network", "rm", name)


if __name__ == "__main__":
    main()
