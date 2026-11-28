"""Scrape the production PIAS ASGI application over a loopback TCP socket."""
from pathlib import Path
from socket import socket
from threading import Thread
from time import sleep
from urllib.request import urlopen

import uvicorn
import yaml
from prometheus_client.parser import text_string_to_metric_families
from api.production_main import app


def main():
    config = yaml.safe_load(Path("backend/deploy/rehealth/observability/prometheus.yml").read_text())
    job = next(job for job in config["scrape_configs"] if "pias" in job["job_name"])
    server = uvicorn.Server(uvicorn.Config(app, access_log=False, log_level="warning"))
    with socket() as listener:
        listener.bind(("127.0.0.1", 0))
        listener.listen()
        base = f"http://127.0.0.1:{listener.getsockname()[1]}"
        thread = Thread(target=server.run, kwargs={"sockets": [listener]}, daemon=True)
        thread.start()
        try:
            for _ in range(100):
                if server.started:
                    break
                sleep(0.05)
            def scrape():
                with urlopen(base + job.get("metrics_path", "/metrics"), timeout=3) as reply:
                    assert reply.headers.get_content_type() == "text/plain"
                    families = text_string_to_metric_families(reply.read().decode())
                    values = [s for f in families for s in f.samples if s.name == "pias_http_requests_total"]
                    assert all(set(s.labels) == {"status_class"} for s in values)
                    return sum(s.value for s in values if s.labels["status_class"] == "2xx"), reply.headers["Content-Type"]
            before, _ = scrape()
            with urlopen(base + "/health", timeout=3) as health:
                assert health.status == 200
            after, mime = scrape()
            assert after - before == 1 and scrape()[0] == after
            print(f"{job['job_name']} {job.get('metrics_path', '/metrics')} {mime}, 2xx {before} -> {after}")
        finally:
            server.should_exit = True
            thread.join(5)


if __name__ == "__main__":
    main()
