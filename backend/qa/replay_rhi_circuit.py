"""Replay synthetic home requests on a dedicated loopback Jeecg and model-service."""
import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from hashlib import sha256
import json
import os
from pathlib import Path
import re
from time import sleep
from urllib.error import HTTPError
from urllib.request import Request, urlopen


RISK = "/rehealth/mobile/features/evaluate"
SERIES = "/rehealth/mobile/rhi/evaluate-series"
FIELDS = ("age gender bmi sbp dbp fasting_glucose total_cholesterol ldl hdl triglycerides "
          "exercise_days smoking drinking diabetes_history hypertension_history family_history").split()


def request(base, path, payload=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["X-Access-Token"] = token
    req = Request(base + path, None if payload is None else json.dumps(payload).encode(), headers)
    try:
        response = urlopen(req, timeout=15)
    except HTTPError as error:
        response = error
    with response:
        return response.status, json.load(response)


def counts(model):
    with urlopen(model + "/metrics", timeout=5) as response:
        metrics = response.read().decode()
    pattern = r'^rehealth_model_requests_total\{operation="(rhi_evaluate|risk_evaluate)",outcome="(\w+)"\} (\S+)$'
    return Counter({(route, outcome): int(float(count)) for route, outcome, count
                    in re.findall(pattern, metrics, re.MULTILINE)})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fixture", type=Path, help="28 rows from Android RhiParityFixtureTest")
    parser.add_argument("--expect", required=True, choices=["shared", "isolated"])
    parser.add_argument("--jeecg-port", required=True, type=int)
    parser.add_argument("--device-port", required=True, type=int)
    parser.add_argument("--model-port", required=True, type=int)
    parser.add_argument("--concurrent", action="store_true", help="send three overlapping home requests")
    args = parser.parse_args()
    jeecg = f"http://127.0.0.1:{args.jeecg_port}/jeecg-boot"
    model = f"http://127.0.0.1:{args.model_port}"
    status, login = request(jeecg, "/sys/mLogin", {"username": os.environ["RHI_QA_USER"],
                                                "password": os.environ["RHI_QA_PASSWORD"]})
    assert (status, login.get("code")) == (200, 200), "QA login failed"
    token = login["result"]["token"]
    rows = json.loads(args.fixture.read_text())
    assert len(rows) == 28
    payload = {"evaluations": [json.loads(row["request"]) for row in rows]}
    print("RHI series sha256", sha256(json.dumps(payload, sort_keys=True).encode()).hexdigest())
    cvd = {"featureVector": {"featureQuality": {
        field: {"status": "MISSING", "source": "UNKNOWN", "reason": "QA_SYNTHETIC"} for field in FIELDS
    }}}
    # Historical independent probe supplied an empty quality map outside featureVector.
    old_probe = {"featureVector": dict(zip(FIELDS, (52, 1, 27, 145, 90, 6.2, 5.8, 3.9, 1.1, 2.1,
                                                    2, 1, 0, 0, 1, 0))), "featureQuality": {}}

    def check_day(report, row):
        index = report["dynamic_health_index"]
        confidence = report["data_confidence"]
        assert (report["product_tier"], index["raw_score"], index["score"], confidence["score"],
                confidence["grade"], report["domains"], sorted(confidence["missing_fields"]),
                sorted(confidence["low_confidence_fields"])) == (
                    row["tier"], row["raw"], row["score"], row["confidence"], row["grade"], row["domains"],
                    sorted(row["missing"]), sorted(row["low"]))

    def series(expected):
        before = counts(model)
        http, response = request(jeecg, SERIES, payload, token)
        delta = counts(model) - before
        print(SERIES, http, response.get("code"), "outbound", dict(delta), flush=True)
        assert (http, response["code"]) == (200, expected)
        if expected != 200:
            assert not response.get("result") and not delta
            return
        reports = response["result"]["evaluations"]
        assert delta == {("rhi_evaluate", "success"): 28} and len(reports) == len(rows)
        for report, row in zip(reports, rows):
            check_day(report, row)

    def home_read(path):
        base = f"http://127.0.0.1:{args.device_port}" if path.startswith("measurements/") else jeecg
        http, response = request(base, "/rehealth/mobile/" + path, token=token)
        print("home GET", path.split("?")[0], http, response.get("code"), flush=True)
        assert (http, response["code"]) == (200, 200)

    def risk(body):
        http, response = request(jeecg, RISK, body, token)
        assert (http, response["code"]) == (200, 500) and not response.get("result")
        return [http, response["code"]]

    # An invalid RHI day reaches the model and surfaces a real business error.
    before = counts(model)
    http, rejected = request(jeecg, SERIES, {"evaluations": [{}]}, token)
    assert (http, rejected["code"]) == (200, 503) and not rejected.get("result")
    assert counts(model) - before == {("rhi_evaluate", "client_error"): 1}
    series(200)
    before = counts(model)
    print("old probe", [risk(old_probe) for _ in range(3)])
    assert counts(model) - before == {("risk_evaluate", "client_error"): 3}
    series(200)
    before = counts(model)
    home_read("behavior-records/today?date=2026-11-30&zoneOffsetMinutes=480")
    home_read("agent/conversations/latest")
    if args.concurrent:
        with ThreadPoolExecutor(max_workers=3) as pool:
            pending = [pool.submit(risk, cvd) for _ in range(3)]
            home_read("measurements/recent?limit=200")
            results = [task.result() for task in pending]
    else:
        results = [risk(cvd)]
        home_read("measurements/recent?limit=200")
        results.append(risk(cvd))
    for path in ["profile", "interviews/latest", "risk/latest", "interventions/today"]:
        home_read(path)
    if not args.concurrent:
        results.append(risk(cvd))
    delta = counts(model) - before
    print(RISK, results, "outbound", dict(delta), flush=True)
    assert delta == {("risk_evaluate", "unavailable"): 3}
    # Direct controls skip Jeecg and therefore cannot reset its breaker.
    http, error = request(model, "/v1/cvd/risk/evaluate", cvd)
    assert (http, error["detail"]["code"]) == (503, "model_unavailable")
    scores = []
    for day, row in zip(payload["evaluations"], rows):
        model_request = deepcopy(day)
        if len(scores) >= 7:
            model_request["history"]["display_score_7d_ago"] = scores[-7]
        http, direct = request(model, "/v2/rhi/evaluate", model_request)
        assert http == 200
        check_day(direct, row)
        scores.append(direct["dynamic_health_index"]["score"])
    print("direct RHI control", len(scores), "matched", flush=True)
    series(503 if args.expect == "shared" else 200)
    before = counts(model)
    risk(cvd)
    assert counts(model) == before, "CVD circuit must remain open across RHI"
    sleep(31)
    series(200)
    before = counts(model)
    risk(cvd)
    assert counts(model) - before == {("risk_evaluate", "unavailable"): 1}
    print("cooldown expired; genuine CVD error forwarded again", flush=True)


if __name__ == "__main__":
    main()
