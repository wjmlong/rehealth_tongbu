# ReHealth telemetry contract

`rehealth-telemetry-contract` is the dependency-free business contract shared by Jeecg compatibility tests and the Device Service. It contains only versioned request/response DTOs and boundary validation; persistence, authentication, Kafka and Spring wiring remain in their owning services.

The public Android shape remains compatible with `d2-v1` and `telemetry-v1`.
New producers use top-level `schemaVersion: telemetry-v2`; v2 adds bounded
`dietRecords` with meal type, consumed time, description, energy/macronutrients,
fiber, sodium and source. A client-supplied `userId` is rejected:
Gateway/service authentication establishes ownership after client validation.

Run:

```powershell
mvn -f backend/contracts/telemetry/pom.xml test -Dfixtures=src/test/resources/legacy-valid
mvn -f backend/contracts/telemetry/pom.xml test -Dtest=TelemetryContractRejectionTest
```

The V5 Timescale writer checks replay content. A 409 content conflict is terminal. An identical source fact in a new batch is counted in the received batch but stored once; the batch has its own durable receipt and Outbox events. For HBand daily step totals (source `hband_wearable`, activity type `daily_steps`), a later observation in a new batch can advance the same daily row when steps, distance and calories are nondecreasing and duration and average heart rate are unchanged. An older consistent observation leaves the current row intact. Contradictory observations and reused batch IDs with different content still return 409. See [Device Service](../../device-service/README.md).
