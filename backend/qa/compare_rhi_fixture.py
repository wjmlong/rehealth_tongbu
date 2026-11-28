"""Compare Android JUnit fixture output with the production model-service evaluator."""
import json
from pathlib import Path
import sys

from app.rhi import RhiEvaluateRequest, RhiPreviewEngine

rows = json.loads(Path(sys.argv[1]).read_text())
assert {row["tier"] for row in rows} == {"lite", "standard", "clinical"}
for i, row in enumerate(rows):
    model = RhiEvaluateRequest.model_validate_json(row["request"])
    result = RhiPreviewEngine().evaluate(model)
    assert result.data_confidence.grade == row["grade"]
    actual = (result.product_tier.value, result.dynamic_health_index.raw_score, result.dynamic_health_index.score,
              result.data_confidence.score, result.domains.model_dump(),
              sorted(result.data_confidence.missing_fields), sorted(result.data_confidence.low_confidence_fields))
    expected = (row["tier"], row["raw"], row["score"], row["confidence"], row["domains"],
                sorted(row["missing"]), sorted(row["low"]))
    assert actual == expected, (i, actual, expected)
print(f"{len(rows)} Android JVM and model-service evaluations matched")

boundaries = json.loads(Path(sys.argv[1] + ".boundaries").read_text())
for value, expected in boundaries["grades"].items():
    assert RhiPreviewEngine._confidence_grade(float(value)) == expected
for value, expected in boundaries["history"].items():
    assert RhiPreviewEngine._cold_start_status(int(value)) == expected
print("18 confidence and history boundary decisions matched")
