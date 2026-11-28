"""cvd-score-band-v1, matching the model-service class-1 score contract."""


def risk_level(score: float) -> str:
    if score < 0.25:
        return "low"
    if score < 0.50:
        return "moderate"
    if score < 0.75:
        return "high"
    return "very_high"
