# ADR-001: Gateway route ownership and service trust

Status: Accepted, version 1, 2026-07-23.

The public edge owns routing. `/jeecg-boot/rehealth/mobile/**` remains Android-compatible and Jeecg owns authenticated orchestration. During the Device Service migration, Gateway may route telemetry upload and recent-read operations to Device Service only after the signed cutover gate passes; every other mobile route remains with Jeecg. No internal service publishes a public port.

The client supplies `X-Access-Token` to the public edge. Device Service presents it to Jeecg over the credential-protected internal channel. Jeecg resolves the user and validates the optional tenant selection and the device binding on upload. Recent reads are user-wide within the resolved tenant, with personal scope for older clients that omit the tenant. Edge and Gateway discard internal headers and block access to internal endpoints. Service credentials and tokens never enter Kafka events, evidence, or logs.

The frozen public shapes are in `openapi/rehealth-mobile-v1.openapi.json`. Route changes require a new contract version and an explicit Android migration.
