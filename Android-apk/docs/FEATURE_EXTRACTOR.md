# CVD Feature Extractor

> 状态更新（2026-11-27）：`HealthFeatureExtractor` 与 `HealthMemorySnapshot` 现使用可注入本地时区
> `zoneId: ZoneId = ZoneId.systemDefault()` 划分自然日（修复 00:00–07:59 本地时间被偏移到 UTC 前一日的问题）；
> `exercise_days` 改为按本地自然日聚合历史活动，满足单日总步数 `>= 6,000`（`maxOf(日汇总最大步数, 分段累加步数)`）
> 或等效中强度时长 `>= 30` 分钟（高强度类型按 2 倍折算）即计入有效运动日。
>
> 状态更新（2026-08-21）：本文的数值守卫经代码复核仍准确（年龄 18–120、BMI 10–80、
> 血压 70–250/40–150 且收缩压>舒张压、步数 0–100,000、活动时长 0–1,440 分钟、
> 化验有限正值 ≤1,000）。“Current Scope”中 C1 未接线 UI/风险/上传的描述已过时，特征提取现已接入 `features/evaluate` 链路。
> RHI v2 草稿映射器仍不接 Retrofit/Room/UI（该条不变）。

This document defines the Android-local CVD feature extraction contract for the MVP.

## Contract

`HealthFeatureExtractor` produces a `CvdFeatureVector` with these 16 model fields:

- `age`
- `gender`
- `bmi`
- `sbp`
- `dbp`
- `fasting_glucose`
- `total_cholesterol`
- `ldl`
- `hdl`
- `triglycerides`
- `exercise_days`
- `smoking`
- `drinking`
- `diabetes_history`
- `hypertension_history`
- `family_history`

Every field has a `FeatureQuality` entry keyed by the snake_case field name. The quality entry records status, source, observation time when known, and a short reason.

## Sources

- Baseline profile/interview data: `age`, `gender`, `bmi`, `smoking`, `drinking`, `diabetes_history`, `hypertension_history`, `family_history`.
- Ring measurements: `sbp`, `dbp`, and step-derived `exercise_days`.
- Ring activities: activity-derived `exercise_days`.
- Clinical lab input: `fasting_glucose`, `total_cholesterol`, `ldl`, `hdl`, `triglycerides`.

`HealthMemorySnapshot.fromPatientProfile` maps the current patient MVP profile DTO into the extractor input model. The local interview free-text baseline can be carried in `interviewBaselineText`, but C1 does not parse unstructured medical facts from free text.

## Missing Data

The extractor does not invent missing medical values. Missing lab values remain `null` and receive `FeatureQualityStatus.MISSING`.

Implausible values are rejected as `null` with `FeatureQualityStatus.LOW_CONFIDENCE`. Current guards include:

- Adult age range: 18 to 120.
- BMI range: 10 to 80.
- Blood pressure: systolic 70 to 250 mmHg, diastolic 40 to 150 mmHg, systolic greater than diastolic.
- Step rows: 0 to 100,000 steps.
- Activity rows: non-negative distance/calories, 0 to 100,000 steps, 0 to 1,440 minutes.
- Lab rows: finite positive values up to a broad 1,000 upper bound. Units must already match the backend/model contract.

## Ring Data Rules

- Blood pressure uses the most recent plausible `ring_measurements` row where `metric_type == BLOOD_PRESSURE`.
- Duplicate blood pressure rows with the same timestamp and values are ignored for selection.
- `exercise_days` counts distinct local calendar dates (`ZoneId`, default `ZoneId.systemDefault()`) in the last 7 days where daily aggregate/session steps reach `>= 6,000` OR `moderateEquivalentMinutes >= 30` (with vigorous activity types `running/run/hiit/vigorous/high_intensity` counted as `2x` minutes).
- Sleep sessions are summarized on `HealthMemorySnapshot.sleepSummary` for local memory/context. Sleep is not included in the CVD 16-feature vector.

## Current Scope

C1 adds the pure extractor and unit tests. It does not wire feature extraction into upload, risk scoring, BLE collection, or Compose UI.

## RHI v2 readiness

`RhiV2DraftMapper` provides an additive migration draft for the future
`rhi-core32-v2` contract. It only carries fields whose semantics remain valid:
age, biological sex, BMI, lipids, fasting glucose with an explicit metric,
nicotine exposure, and diabetes status.

It deliberately does not relabel:

- the latest `sbp`/`dbp` as a validated seven-day home average;
- `exercise_days` as steps, MVPA, sedentary time, or activity regularity;
- hypertension history as medication status.
- generic family history as premature CVD family history.

All 32 v2 fields receive an explicit quality entry and unavailable values remain
`null/MISSING`. The DTO and mapper are not connected to Retrofit, Room, or UI.
The current production path remains CVD-16 until JeecgBoot exposes a durable,
versioned v2 contract.
