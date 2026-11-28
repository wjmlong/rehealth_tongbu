"""Check deployed scorer classifications against the versioned score-band contract."""
from bisect import bisect_right
import json
from math import nextafter
from pathlib import Path

from app.risk_scorer import RealCatBoostRiskScorer, MockRiskScorer
from healthagent.pias.attribution.individual import IndividualAttributor
from healthagent.pias.enhanced_scorer import EnhancedCVDRiskScorer
from healthagent.pias.risk_scorer import CVDRiskScorer


contract = json.loads(Path("backend/contracts/model/cvd-score-band-v1.json").read_text())
bounds = contract["lowerBoundsInclusive"]
points = [bounds[0], contract["upperBoundInclusive"]]
for bound in bounds[1:]:
    points.extend([nextafter(bound, 0.0), bound, nextafter(bound, 1.0)])
for value in points:
    label = contract["labels"][bisect_right(bounds, value) - 1]
    for grade in (RealCatBoostRiskScorer._risk_level, MockRiskScorer._risk_level, CVDRiskScorer._grade,
                  EnhancedCVDRiskScorer._grade, IndividualAttributor()._get_risk_level):
        assert grade(value) == label, (grade, value, label)
print(f"{len(points)} inputs across five production grading paths matched {contract['version']}")
