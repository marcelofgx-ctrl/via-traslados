# Vía 1.1.0 — Traffic rollout gate (not deployed)
- Existing live bundle is the base; do not deploy repository backend/worker.js over production.
- Wrap the exact active API and web defaults with traffic-live-adapter.mjs. Preserve all named exports, bindings, routes, compatibility date, asset manifest, secrets, cron and prior deployment IDs.
- Set VIA_TRAFFIC_ENABLED=false and VIA_TRAFFIC_CAPTURE=false initially. Never put analytics credentials or crypto keys in APK or repository.
- Use a dedicated TRAFFIC_DB, separate from bookings, initialize schema and capture_since only when collection starts.
- Require distinct 32-byte base64 HMAC/AES secrets and TRAFFIC_BUDGET binding. Rate limits are local/approximate: not a global D1 quota guarantee. Keep capture disabled until an account budget and reliable global guard are validated.
- Set VIA_TRAFFIC_PURGE=true only with a verified cleanup schedule and expired-row monitoring. Seven-day raw events; audit log proposed 90 days. No long-term IP retention until reviewed.
- Do not activate security blocking. GraphQL zone access remains denied until a least-privilege token is supplied. Verify Workers billing plan before provisioning.
- APK publication must reuse production-signing, manifest compatibility patch, monotonic VersionCode > 4103, verified rollback and distribution control.
- Country schema, full live bundle regression, end-to-end authenticated access, D1 budget, privacy notice and production provisioning are release blockers.

## Accepted event budget
The dedicated schema now atomically caps accepted events at 1,500 per UTC day across both sources. Local rate limiting is still required. Estimated accepted-event writes include the event row, its two indexes and budget row (roughly 6,000 writes/day before deletion and other operations; verify actual D1 metrics). Rejected requests still incur reads and Worker invocations, so the cap alone cannot guarantee the account remains below quota. Retention deletes and audit/review operations are additional. Do not enable capture if headroom or cleanup is unverified.
## Web routing
Static assets can bypass Worker code. Preserve existing run_worker_first and public assets unless a separately validated narrow HTML routing change or page beacon is approved. Historical RUM does not depend on custom capture. Never claim all requests are captured.
