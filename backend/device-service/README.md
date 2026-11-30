# ReHealth Device Service

Independent Spring Boot 3.5.5 / Java 17 boundary for authenticated wearable
telemetry. It reuses the versioned sources from `backend/contracts/telemetry`
and exposes:

- `POST /rehealth/mobile/measurements/batch`
- `GET /rehealth/mobile/measurements/recent`
- `GET /rehealth/internal/v1/operations/status`
- `GET /rehealth/internal/v1/operations/users/{userId}/health`
- `GET /rehealth/internal/v1/operations/users/{userId}/intervention-context`
- `GET /rehealth/internal/v1/operations/users/{userId}/insurance-recent`
- `POST /rehealth/internal/v1/operations/viomi/users/{userId}/batch`
- `/actuator/health` and `/actuator/health/readiness`
- `/v3/api-docs`

身份与持久化采用失败关闭：设备授权经 JeecgBoot
`POST /rehealth/internal/v1/identity/authorize-device`，遥测写入 TimescaleDB。
近期数据通过 Jeecg `POST /rehealth/internal/v1/identity/authorize-recent` 解析
会话，按用户与租户读取多个设备的历史并保留 Android 所需的 `deviceId` 字段。
云米同步和回调由 Jeecg 根据同一绑定授权写入个人分区，按归属、批次和规范化
记录 ID 处理重试与重叠数据。保险工作台内部读取要求服务凭据，只读取经 Jeecg
授权的目标用户及其租户和个人历史分区。
PostgreSQL 17 / TimescaleDB schema 与 Flyway 生命周期由
`src/main/resources/db/migration/timescale/`（V1–V4，V4 增加
`hardware_diet_record`）管理；每个被接受的批次、规范化遥测、质量/拒绝记录、
对账状态与版本化 Outbox 事件在同一 Timescale 事务内提交，重复重放返回原始收据
而不新增行。Kafka 发布是独立关注点。本模块不复制 Jeecg 仓库或模型职责。

Readiness is `OUT_OF_SERVICE` until both identity authorization and telemetry
storage report ready. The HTTP identity adapter requires
`REHEALTH_IDENTITY_BASE_URL`, `REHEALTH_IDENTITY_READINESS_URL`, an internal
service credential, and `REHEALTH_IDENTITY_ENABLED=true`. Kafka is deliberately
not a readiness dependency.
The Jeecg readiness URL is `/rehealth/internal/v1/identity/ready`. A successful
probe confirms both services can use the mounted credential.

Set `REHEALTH_HARDWARE_DB_ENABLED=true` with
`REHEALTH_HARDWARE_DB_URL`, `REHEALTH_HARDWARE_DB_USERNAME`, and either
`REHEALTH_HARDWARE_DB_PASSWORD` or `REHEALTH_HARDWARE_DB_PASSWORD_FILE` to run
the Timescale migrations at startup. Retention defaults are 730 days for
normalized measurement/session telemetry, 90 days for signal metadata, 1,095
days for operational history, and 30 days for published outbox rows. Failed or
unresolved outbox work is never removed by the lifecycle job.

Run:

```bash
mvn -f backend/device-service/pom.xml test
```

## Legacy MySQL hardware migration

`scripts/migrate_hardware.py` dark-migrates all six legacy hardware tables
without changing Gateway routes or deleting MySQL rows. Configure
`REHEALTH_HARDWARE_MYSQL_DSN`, `REHEALTH_TIMESCALE_DSN`, and the source
database tenant through `REHEALTH_MIGRATION_TENANT_ID`, then run:

```bash
python backend/device-service/scripts/migrate_hardware.py migrate
python backend/device-service/scripts/migrate_hardware.py reconcile \
  --output /approved-evidence/reconciliation.json
```

Pages are ordered by each table's legacy UTC time column and source ID. Each
target upsert and `hardware_migration_checkpoint` advance commit in one
Timescale transaction. An interrupted `PENDING` checkpoint resumes after the
last committed time/ID; a completed `VERIFIED` checkpoint is rescanned on the
next run so late-arriving legacy rows are included without duplicating target
rows.

Legacy MySQL `DATETIME(3)` values are interpreted as UTC. Existing UUIDs are
preserved; non-UUID IDs use deterministic UUIDv5 mapping. Nullable client
record IDs become `legacy:<table>:<source-id>`. Legacy `COMMITTED` batches map
to `PERSISTED`, null quality JSON maps to `{}`, raw `payload_ref` is never
migrated, and legacy quality messages are represented only by a SHA-256 detail
code.

The reconciliation artifact contains only credential-free DSN fingerprints,
schema versions, the UTC window, per-table and per-tenant/user/device/day
counts, canonical hashes and samples, recent-query shadow comparisons,
mismatches, eligibility, the full Git SHA, and creation/expiry times. Its JSON
is canonicalized and written once so cosign signs the exact bytes:

```bash
python backend/device-service/scripts/migrate_hardware.py sign \
  --reconciliation reconciliation.json \
  --signature reconciliation.sig
python backend/device-service/scripts/migrate_hardware.py verify \
  --reconciliation reconciliation.json \
  --signature reconciliation.sig
python backend/qa/hardware_migration_gate.py reconciliation \
  --report reconciliation.json \
  --signature reconciliation.sig \
  --verify-key-env REHEALTH_CUTOVER_VERIFY_KEY
```

The private key is accepted only through
`REHEALTH_CUTOVER_SIGNING_KEY`; the CLI never writes it. The QA gate validates
the report and signature but always records `route_changed=false`. Gateway
cutover remains a separate task.

### Batch conflicts and Outbox recovery

V5 adds a nullable batch-content digest, a claim index on (available_at, created_at, id) for PENDING, FAILED and PUBLISHING, and a comparison function. Each binding serializes its writes inside the transaction. A replay of the same batch and content returns its original receipt. Different batch IDs get their own receipt/event set; identical facts sharing the table’s binding, time, type and stable source key are stored once. Contradictory content at that key returns 409 and rolls back the whole batch. For HBand daily step totals (source `hband_wearable`, activity type `daily_steps`), a later observation in a new batch can advance the same daily row when steps, distance and calories are nondecreasing and duration and average heart rate are unchanged. An older consistent observation leaves the current row intact. Contradictory observations and reused batch IDs with different content still return 409. Pre-V5 receipts lack the digest; missing record IDs fall back to a batch-local key. Stable IDs and the same event time are required for cross-batch deduplication. ACK/retry/quarantine verify the current attempt so an older publisher cannot overwrite a reclaimed lease.
