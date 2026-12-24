// This adapter targets only d1-fixture.sql, not an existing deployed schema.
const visibleActor = `
  EXISTS (
    SELECT 1 FROM fixture_staff_session AS ss
    JOIN fixture_staff AS s ON s.id = ss.staff_id
    JOIN fixture_booking AS b ON b.id = c.booking_id
    WHERE ss.id = ? AND ss.staff_id = ? AND ss.revoked = 0
      AND ss.expires_at > unixepoch()
      AND s.role = ? AND s.role IN ('admin', 'driver')
      AND s.approved = 1 AND s.verified = 1 AND s.is_master = 0
      AND (s.role = 'admin' OR
        (b.driver_id = s.id AND c.kind IN ('assigned', 'confirmed', 'cancelled')))
  )`;

export const pendingQuery = `
  WITH candidates AS MATERIALIZED (
    SELECT booking_id, kind, created_at FROM fixture_mobility_outbox
    WHERE (booking_id, kind) > (?, ?)
    ORDER BY booking_id, kind LIMIT ?
  )
  SELECT c.booking_id, c.kind, c.created_at,
    (${visibleActor} AND NOT EXISTS (
      SELECT 1 FROM fixture_mobility_event_ack AS a
      WHERE a.recipient_key = ? AND a.booking_id = c.booking_id AND a.kind = c.kind
    )) AS deliver
  FROM candidates AS c ORDER BY c.booking_id, c.kind`;

export const acknowledgeQuery = `
  INSERT INTO fixture_mobility_event_ack (recipient_key, booking_id, kind, acknowledged_at)
  SELECT ?, c.booking_id, c.kind, unixepoch()
  FROM fixture_mobility_outbox AS c
  WHERE c.booking_id = ? AND c.kind = ? AND ${visibleActor}
  ON CONFLICT (recipient_key, booking_id, kind)
  DO UPDATE SET acknowledged_at = fixture_mobility_event_ack.acknowledged_at
  RETURNING booking_id`;

export const intentQuery = `
  SELECT i.booking_id AS id, i.status, i.service_type AS serviceType
  FROM fixture_intent AS i
  JOIN fixture_customer_session AS cs ON cs.customer_id = i.customer_id
  WHERE i.request_id = ? AND i.customer_id = ? AND cs.id = ?
    AND cs.revoked = 0 AND cs.expires_at > unixepoch()`;

export function createFixtureD1Repository(db) {
  if (!db || typeof db.prepare !== 'function') throw new TypeError('D1 binding required');
  return {
    async listPending({ recipientKey, actor, after, limit, maxWork }) {
      if (!Number.isInteger(limit) || limit < 1 || limit > 51 ||
          !Number.isInteger(maxWork) || maxWork < limit || maxWork > 256) {
        throw new RangeError('Invalid query budget');
      }
      const result = await db.prepare(pendingQuery).bind(
        after?.bookingId ?? '', after?.kind ?? '', maxWork + 1,
        actor.sessionId, actor.staffId, actor.role, recipientKey
      ).all();
      if (!result.success || !Array.isArray(result.results) || result.results.length > maxWork + 1) {
        throw new Error('Pending query failed');
      }
      const candidates = result.results;
      const visible = [];
      for (const candidate of candidates.slice(0, maxWork)) {
        if (candidate.deliver === 1) {
          visible.push({
            booking_id: candidate.booking_id, kind: candidate.kind, created_at: candidate.created_at
          });
          if (visible.length === limit) return { rows: visible, continuation: null };
        }
      }
      const last = candidates[maxWork - 1];
      return {
        rows: visible,
        continuation: candidates.length > maxWork ? {
          bookingId: last.booking_id, kind: last.kind, createdAt: last.created_at
        } : null
      };
    },
    async acknowledgeVisible({ recipientKey, bookingId, kind, actor }) {
      const result = await db.prepare(acknowledgeQuery).bind(
        recipientKey, bookingId, kind, actor.sessionId, actor.staffId, actor.role
      ).all();
      if (!result.success || !Array.isArray(result.results)) throw new Error('ACK query failed');
      return result.results.length === 1;
    },
    async findOwnMobilityIntent({ requestId, customerId, sessionId }) {
      const result = await db.prepare(intentQuery).bind(requestId, customerId, sessionId).all();
      if (!result.success || !Array.isArray(result.results) || result.results.length > 1) {
        throw new Error('Intent query failed');
      }
      return result.results[0] ?? null;
    }
  };
}
