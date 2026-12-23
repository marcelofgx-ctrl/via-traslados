const EVENT_KINDS = new Set([
  'requested',
  'quoted',
  'accepted',
  'assigned',
  'confirmed',
  'cancelled'
]);
const DRIVER_EVENT_KINDS = new Set(['assigned', 'confirmed', 'cancelled']);
const INTENT_STATUSES = new Set([
  'requested',
  'quoted',
  'accepted',
  'assigned',
  'confirmed',
  'cancelled'
]);
const MAX_PAGE_SIZE = 50;
const OUTBOX_BATCH_SIZE = 100;
const MAX_ACK_BODY_BYTES = 4096;
const EVENT_ID_PATTERN = /^mob1_[A-Za-z0-9_-]{43}$/;
const UUID_V4_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function json(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store'
    }
  });
}

function hiddenNotFound() {
  return json(404, { error: 'not_found' });
}

function compareParts(left, right) {
  return left < right ? -1 : left > right ? 1 : 0;
}

function eventKey(event) {
  if (!event || typeof event.booking_id !== 'string' || !event.booking_id ||
      !EVENT_KINDS.has(event.kind) ||
      !(typeof event.created_at === 'string' || Number.isSafeInteger(event.created_at))) {
    throw new TypeError('Invalid outbox record');
  }
  return {
    bookingId: event.booking_id,
    kind: event.kind,
    createdAt: String(event.created_at)
  };
}

function compareKeys(left, right) {
  return compareParts(left.bookingId, right.bookingId) ||
    compareParts(left.kind, right.kind) ||
    compareParts(left.createdAt, right.createdAt);
}

function base64Url(bytes) {
  let binary = '';
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

async function hmac(value, secret) {
  const keyBytes = new TextEncoder().encode(secret);
  const key = await globalThis.crypto.subtle.importKey(
    'raw',
    keyBytes,
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const signature = await globalThis.crypto.subtle.sign(
    'HMAC',
    key,
    new TextEncoder().encode(value)
  );
  return base64Url(new Uint8Array(signature));
}

function validOpaqueIdKey(secret) {
  return typeof secret === 'string' && new TextEncoder().encode(secret).byteLength >= 32;
}

async function stableRecipientKey(staffId, secret) {
  if (typeof staffId !== 'string' || !staffId || staffId.length > 256) {
    throw new TypeError('Invalid authenticated staff identity');
  }
  return `r1_${await hmac(`via-mobility-recipient:v1\u0000${staffId}`, secret)}`;
}

async function stableEventId(recipientKey, event, secret) {
  const key = eventKey(event);
  return `mob1_${await hmac(
    `via-mobility-event:v1\u0000${recipientKey}\u0000${key.bookingId}\u0000${key.kind}`,
    secret
  )}`;
}

function eligibleForStaff(event, staff) {
  return staff.role === 'admin' ||
    (staff.role === 'driver' && DRIVER_EVENT_KINDS.has(event.kind));
}

function validStaff(staff) {
  if (!staff || typeof staff.id !== 'string' || !staff.id) return false;
  if (staff.role === 'admin') return staff.verified === true;
  return staff.role === 'driver' && staff.approved === true && staff.verified === true;
}

function validCustomer(customer) {
  return customer && typeof customer.customerId === 'string' && customer.customerId.length > 0;
}

async function readJsonLimited(request) {
  const contentLength = request.headers.get('Content-Length');
  if (contentLength && (!/^\d+$/.test(contentLength) || Number(contentLength) > MAX_ACK_BODY_BYTES)) {
    throw new RangeError('Body too large');
  }

  const reader = request.body?.getReader();
  if (!reader) throw new SyntaxError('Missing body');
  const decoder = new TextDecoder();
  let size = 0;
  let text = '';
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > MAX_ACK_BODY_BYTES) {
      await reader.cancel();
      throw new RangeError('Body too large');
    }
    text += decoder.decode(value, { stream: true });
  }
  text += decoder.decode();
  return JSON.parse(text);
}

async function currentAssignment(repository, staff, event) {
  if (staff.role !== 'driver') return true;
  return await repository.isCurrentlyAssigned({
    bookingId: event.booking_id,
    driverId: staff.id
  }) === true;
}

function validIntent(intent, requestId) {
  return intent &&
    intent.id === requestId &&
    typeof intent.status === 'string' &&
    INTENT_STATUSES.has(intent.status) &&
    typeof intent.service === 'string' &&
    intent.service.length > 0 &&
    intent.service.length <= 80;
}

export function createMobilityDeliveryHandler({
  environment,
  sessions,
  repository,
  now = () => Date.now()
}) {
  return async function handle(request) {
    if (environment?.mobilityDeliveryEnabled !== true ||
        !validOpaqueIdKey(environment?.opaqueIdKey)) return hiddenNotFound();
    const opaqueIdKey = environment.opaqueIdKey;

    const url = new URL(request.url);
    const isFeed = url.pathname === '/api/operator/mobility-events' && request.method === 'GET';
    const isAck = url.pathname === '/api/operator/mobility-events/ack' && request.method === 'POST';
    const intentMatch = request.method === 'GET' &&
      url.pathname.match(/^\/api\/customer\/mobility-intents\/([^/]+)$/);
    if (!isFeed && !isAck && !intentMatch) return hiddenNotFound();

    if (!repository || typeof repository !== 'object' || !sessions || typeof sessions !== 'object') {
      return json(503, { error: 'unavailable' });
    }

    try {
      if (intentMatch) {
        let requestId;
        try {
          requestId = decodeURIComponent(intentMatch[1]).toLowerCase();
        } catch {
          return hiddenNotFound();
        }
        if (!UUID_V4_PATTERN.test(requestId)) return hiddenNotFound();
        if (typeof sessions.getAuthorizedCustomerSession !== 'function' ||
            typeof repository.findOwnMobilityIntent !== 'function') {
          return json(503, { error: 'unavailable' });
        }
        const customer = await sessions.getAuthorizedCustomerSession(request);
        if (!validCustomer(customer)) return json(401, { error: 'unauthorized' });
        const intent = await repository.findOwnMobilityIntent({
          requestId,
          customerId: customer.customerId
        });
        if (!intent) return hiddenNotFound();
        if (!validIntent(intent, requestId)) return json(500, { error: 'internal_error' });
        return json(200, {
          id: intent.id,
          status: intent.status,
          service: intent.service
        });
      }

      if (typeof sessions.getAuthorizedStaffSession !== 'function') {
        return json(503, { error: 'unavailable' });
      }
      const staff = await sessions.getAuthorizedStaffSession(request);
      if (!staff) return json(401, { error: 'unauthorized' });
      if (!validStaff(staff)) return json(403, { error: 'forbidden' });

      const recipientKey = await stableRecipientKey(staff.id, opaqueIdKey);
      if (isAck) {
        if (typeof repository.findOutboxByOpaqueId !== 'function' ||
            typeof repository.acknowledgeOnce !== 'function') {
          return json(503, { error: 'unavailable' });
        }
        let body;
        try {
          body = await readJsonLimited(request);
        } catch (error) {
          return json(error instanceof RangeError ? 413 : 400, { error: 'invalid_request' });
        }
        if (!body || typeof body !== 'object' || Array.isArray(body) ||
            typeof body.eventId !== 'string' || !EVENT_ID_PATTERN.test(body.eventId) ||
            Object.keys(body).some(key => key !== 'eventId')) {
          return json(400, { error: 'invalid_request' });
        }

        const event = await repository.findOutboxByOpaqueId({
          recipientKey,
          eventId: body.eventId,
          visibility: { role: staff.role, staffId: staff.id }
        });
        if (!event || !eligibleForStaff(event, staff) ||
            await stableEventId(recipientKey, event, opaqueIdKey) !== body.eventId ||
            !(await currentAssignment(repository, staff, event))) {
          return hiddenNotFound();
        }
        const key = eventKey(event);
        await repository.acknowledgeOnce({
          recipientKey,
          bookingId: key.bookingId,
          kind: key.kind,
          acknowledgedAt: now()
        });
        return json(200, { acknowledged: true });
      }

      const rawLimit = url.searchParams.get('limit');
      const limit = rawLimit === null ? 25 : Number(rawLimit);
      if ((rawLimit !== null && !/^[1-9]\d*$/.test(rawLimit)) ||
          !Number.isInteger(limit) || limit < 1 || limit > MAX_PAGE_SIZE) {
        return json(400, { error: 'invalid_request' });
      }
      const rawCursor = url.searchParams.get('cursor');
      if (rawCursor !== null && !EVENT_ID_PATTERN.test(rawCursor)) {
        return json(400, { error: 'invalid_request' });
      }
      if (typeof repository.listOutbox !== 'function' ||
          typeof repository.findOutboxByOpaqueId !== 'function' ||
          typeof repository.hasAcknowledgement !== 'function') {
        return json(503, { error: 'unavailable' });
      }

      let after = null;
      if (rawCursor !== null) {
        const cursorEvent = await repository.findOutboxByOpaqueId({
          recipientKey,
          eventId: rawCursor,
          visibility: { role: staff.role, staffId: staff.id }
        });
        if (!cursorEvent || !eligibleForStaff(cursorEvent, staff) ||
            await stableEventId(recipientKey, cursorEvent, opaqueIdKey) !== rawCursor ||
            !(await currentAssignment(repository, staff, cursorEvent))) {
          return json(400, { error: 'invalid_cursor' });
        }
        after = eventKey(cursorEvent);
      }

      const visible = [];
      let exhausted = false;
      let scanAfter = after;
      while (visible.length <= limit && !exhausted) {
        const rows = await repository.listOutbox({
          after: scanAfter,
          limit: OUTBOX_BATCH_SIZE,
          visibility: { role: staff.role, staffId: staff.id }
        });
        if (!Array.isArray(rows)) throw new TypeError('Invalid repository result');
        if (rows.length === 0) {
          exhausted = true;
          break;
        }
        const ordered = rows.map(event => ({ event, key: eventKey(event) }))
          .sort((left, right) => compareKeys(left.key, right.key));
        let previous = scanAfter;
        for (const { event, key } of ordered) {
          if (previous && compareKeys(key, previous) <= 0) {
            throw new TypeError('Outbox page is not strictly ordered');
          }
          previous = key;
          scanAfter = key;
          if (!eligibleForStaff(event, staff) ||
              !(await currentAssignment(repository, staff, event))) continue;
          if (await repository.hasAcknowledgement({
            recipientKey,
            bookingId: key.bookingId,
            kind: key.kind
          })) continue;
          visible.push({
            id: await stableEventId(recipientKey, event, opaqueIdKey),
            kind: event.kind,
            createdAt: event.created_at
          });
          if (visible.length > limit) break;
        }
        if (visible.length > limit || rows.length < OUTBOX_BATCH_SIZE) exhausted = true;
      }

      const hasMore = visible.length > limit;
      const events = hasMore ? visible.slice(0, limit) : visible;
      return json(200, {
        events,
        nextCursor: hasMore ? events.at(-1).id : null
      });
    } catch {
      return json(500, { error: 'internal_error' });
    }
  };
}

export const mobilityDeliveryContract = Object.freeze({
  eventKinds: Object.freeze([...EVENT_KINDS]),
  driverEventKinds: Object.freeze([...DRIVER_EVENT_KINDS]),
  maxPageSize: MAX_PAGE_SIZE,
  maxAckBodyBytes: MAX_ACK_BODY_BYTES
});

export async function mobilityEventId(staffId, event, opaqueIdKey) {
  if (!validOpaqueIdKey(opaqueIdKey)) throw new TypeError('Invalid opaque ID key');
  return stableEventId(await stableRecipientKey(staffId, opaqueIdKey), event, opaqueIdKey);
}
