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
  'confirmed',
  'cancelled'
]);
const MAX_PAGE_SIZE = 50;
const MAX_QUERY_WORK = 256;
const MAX_ACK_BODY_BYTES = 4096;
const EVENT_ID_PATTERN = /^mob1_[A-Za-z0-9_-]{43}$/;
const UUID_V4_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;
const BOOKING_ID_PATTERN = /^[A-Za-z0-9_-]{1,128}$/;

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
  if (!event || typeof event.booking_id !== 'string' || !BOOKING_ID_PATTERN.test(event.booking_id) ||
      !EVENT_KINDS.has(event.kind) ||
      !Number.isSafeInteger(event.created_at) || event.created_at < 0) {
    throw new TypeError('Invalid outbox record');
  }
  return {
    bookingId: event.booking_id,
    kind: event.kind,
    createdAt: event.created_at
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
  return (staff.role === 'admin' || staff.role === 'driver') &&
    staff.approved === true && staff.verified === true && staff.isMaster === false;
}

function validSession(session, currentTime) {
  return session && typeof session.sessionId === 'string' && session.sessionId.length > 0 &&
    Number.isSafeInteger(session.expiresAt) && session.expiresAt > currentTime;
}

function clockSeconds(now) {
  const currentTime = now();
  if (!Number.isSafeInteger(currentTime) || currentTime < 0) throw new TypeError('Invalid clock');
  return currentTime;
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

function validIntent(intent) {
  return intent &&
    typeof intent.id === 'string' && BOOKING_ID_PATTERN.test(intent.id) &&
    typeof intent.status === 'string' &&
    INTENT_STATUSES.has(intent.status) &&
    intent.serviceType === 'hourly';
}

async function cursorKey(secret) {
  const material = new TextEncoder().encode(JSON.stringify(['via-mobility-cursor:v3', secret]));
  const digest = await crypto.subtle.digest('SHA-256', material);
  return crypto.subtle.importKey('raw', digest, 'AES-GCM', false, ['encrypt', 'decrypt']);
}

function cursorContext(staff, recipientKey) {
  return new TextEncoder().encode(JSON.stringify([
    'via-mobility-cursor:v3', recipientKey, staff.role, staff.sessionId
  ]));
}

async function encodeCursor(position, staff, recipientKey, secret) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const plaintext = new TextEncoder().encode(JSON.stringify(position));
  const ciphertext = await crypto.subtle.encrypt({
    name: 'AES-GCM', iv, additionalData: cursorContext(staff, recipientKey)
  }, await cursorKey(secret), plaintext);
  return `${base64Url(iv)}.${base64Url(new Uint8Array(ciphertext))}`;
}

async function decodeCursor(cursor, staff, recipientKey, secret) {
  const match = /^([A-Za-z0-9_-]{16})\.([A-Za-z0-9_-]{22,768})$/.exec(cursor);
  if (!match) return null;
  try {
    const bytes = part => Uint8Array.from(atob(part.replace(/-/g, '+').replace(/_/g, '/')),
      char => char.charCodeAt(0));
    const plaintext = await crypto.subtle.decrypt({
      name: 'AES-GCM', iv: bytes(match[1]), additionalData: cursorContext(staff, recipientKey)
    }, await cursorKey(secret), bytes(match[2]));
    const value = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(plaintext));
    if (!value || typeof value !== 'object' || Array.isArray(value) ||
        Object.keys(value).sort().join(',') !== 'bookingId,createdAt,kind' ||
        typeof value.bookingId !== 'string' || !BOOKING_ID_PATTERN.test(value.bookingId) ||
        !EVENT_KINDS.has(value.kind) ||
        !Number.isSafeInteger(value.createdAt) || value.createdAt < 0) return null;
    return value;
  } catch {
    return null;
  }
}

export function createMobilityDeliveryHandler({
  environment,
  sessions,
  repository,
  now = () => Math.floor(Date.now() / 1000)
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
        if (!validSession(customer, clockSeconds(now)) ||
            typeof customer.customerId !== 'string' || !customer.customerId) {
          return json(401, { error: 'unauthorized' });
        }
        const intent = await repository.findOwnMobilityIntent({
          requestId,
          customerId: customer.customerId,
          sessionId: customer.sessionId
        });
        if (!validSession(customer, clockSeconds(now))) return json(401, { error: 'unauthorized' });
        if (!intent) return hiddenNotFound();
        if (!validIntent(intent)) return json(500, { error: 'internal_error' });
        return json(200, {
          id: intent.id,
          status: intent.status,
          serviceType: intent.serviceType
        });
      }

      if (typeof sessions.getAuthorizedStaffSession !== 'function') {
        return json(503, { error: 'unavailable' });
      }
      const staff = await sessions.getAuthorizedStaffSession(request);
      if (!validSession(staff, clockSeconds(now))) return json(401, { error: 'unauthorized' });
      if (!validStaff(staff)) return json(403, { error: 'forbidden' });

      const recipientKey = await stableRecipientKey(staff.id, opaqueIdKey);
      if (isAck) {
        if (typeof repository.acknowledgeVisible !== 'function') {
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
            typeof body.bookingId !== 'string' || !BOOKING_ID_PATTERN.test(body.bookingId) ||
            !EVENT_KINDS.has(body.kind) ||
            Object.keys(body).sort().join(',') !== 'bookingId,eventId,kind') {
          return json(400, { error: 'invalid_request' });
        }
        const event = { booking_id: body.bookingId, kind: body.kind, created_at: 0 };
        if (!eligibleForStaff(event, staff) ||
            await stableEventId(recipientKey, event, opaqueIdKey) !== body.eventId) {
          return hiddenNotFound();
        }
        const acknowledgedAt = clockSeconds(now);
        if (!validSession(staff, acknowledgedAt)) return json(401, { error: 'unauthorized' });
        const acknowledged = await repository.acknowledgeVisible({
          recipientKey,
          bookingId: body.bookingId,
          kind: body.kind,
          actor: { staffId: staff.id, role: staff.role, sessionId: staff.sessionId },
          acknowledgedAt
        });
        if (acknowledged !== true) return hiddenNotFound();
        return json(200, { acknowledged: true });
      }

      const rawLimit = url.searchParams.get('limit');
      const limit = rawLimit === null ? 25 : Number(rawLimit);
      if ((rawLimit !== null && !/^[1-9]\d*$/.test(rawLimit)) ||
          !Number.isInteger(limit) || limit < 1 || limit > MAX_PAGE_SIZE) {
        return json(400, { error: 'invalid_request' });
      }
      const rawCursor = url.searchParams.get('cursor');
      if (typeof repository.listPending !== 'function') {
        return json(503, { error: 'unavailable' });
      }

      let after = null;
      const actor = { role: staff.role, staffId: staff.id, sessionId: staff.sessionId };
      if (rawCursor !== null) {
        const cursor = await decodeCursor(rawCursor, staff, recipientKey, opaqueIdKey);
        if (!cursor) {
          return json(400, { error: 'invalid_cursor' });
        }
        after = cursor;
      }

      const result = await repository.listPending({
        recipientKey, actor, after, limit: limit + 1, maxWork: MAX_QUERY_WORK
      });
      const rows = Array.isArray(result) ? result : result?.rows;
      const continuation = Array.isArray(result) ? null : result?.continuation;
      if (!Array.isArray(rows) || rows.length > limit + 1) {
        throw new TypeError('Invalid repository result');
      }
      const visible = [];
      let previous = after;
      for (const event of rows) {
        const key = eventKey(event);
        if ((previous && compareKeys(key, previous) <= 0) || !eligibleForStaff(event, staff)) {
          throw new TypeError('Invalid pending page');
        }
        previous = key;
        visible.push({
          id: await stableEventId(recipientKey, event, opaqueIdKey),
          bookingId: key.bookingId,
          kind: key.kind,
          createdAt: key.createdAt
        });
      }
      const hasMore = rows.length > limit;
      const events = visible.slice(0, limit);
      let next = hasMore ? eventKey(rows[limit - 1]) : null;
      if (!hasMore && continuation) {
        next = eventKey({
          booking_id: continuation.bookingId, kind: continuation.kind,
          created_at: continuation.createdAt
        });
        if ((previous && compareKeys(next, previous) < 0) ||
            (after && compareKeys(next, after) <= 0)) throw new TypeError('Invalid continuation');
      }
      if (!validSession(staff, clockSeconds(now))) return json(401, { error: 'unauthorized' });
      return json(200, {
        events,
        nextCursor: next ? await encodeCursor(next, staff, recipientKey, opaqueIdKey) : null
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
  maxAckBodyBytes: MAX_ACK_BODY_BYTES,
  maxQueryWork: MAX_QUERY_WORK
});

export async function mobilityEventId(staffId, event, opaqueIdKey) {
  if (!validOpaqueIdKey(opaqueIdKey)) throw new TypeError('Invalid opaque ID key');
  return stableEventId(await stableRecipientKey(staffId, opaqueIdKey), event, opaqueIdKey);
}
