import test from 'node:test';
import assert from 'node:assert/strict';
import {
  createMobilityDeliveryHandler,
  mobilityEventId,
  mobilityDeliveryContract
} from './contract.js';

const kinds = mobilityDeliveryContract.eventKinds;
const outboxFixture = [
  { booking_id: 'B-02', kind: 'requested', created_at: 1_800_000_003 },
  { booking_id: 'B-01', kind: 'confirmed', created_at: 1_800_000_001 },
  { booking_id: 'B-01', kind: 'assigned', created_at: 1_800_000_001 },
  { booking_id: 'B-04', kind: 'cancelled', created_at: 1_799_999_999 },
  { booking_id: 'B-03', kind: 'accepted', created_at: 1_800_000_001 },
  { booking_id: 'B-02', kind: 'quoted', created_at: 1_800_000_003 }
];

function key(event) {
  return {
    bookingId: event.booking_id,
    kind: event.kind,
    createdAt: String(event.created_at)
  };
}

function compare(left, right) {
  return left.bookingId.localeCompare(right.bookingId) ||
    left.kind.localeCompare(right.kind) ||
    left.createdAt.localeCompare(right.createdAt);
}

function syntheticRepository({
  outbox = outboxFixture,
  assignments = new Map(),
  intents = new Map()
} = {}) {
  const acknowledgements = new Map();
  const visibleTo = (event, visibility) =>
    visibility.role === 'admin' ||
    (visibility.role === 'driver' &&
      ['assigned', 'confirmed', 'cancelled'].includes(event.kind) &&
      assignments.get(event.booking_id) === visibility.staffId);
  const ackKey = ({ recipientKey, bookingId, kind }) =>
    `${recipientKey}\u0000${bookingId}\u0000${kind}`;

  return {
    outbox,
    acknowledgements,
    async listOutbox({ after, limit, visibility }) {
      return outbox
        .filter(event => visibleTo(event, visibility))
        .filter(event => !after || compare(key(event), after) > 0)
        .sort((left, right) => compare(key(left), key(right)))
        .slice(0, limit);
    },
    async findOutboxByOpaqueId({ recipientKey: _recipientKey, eventId, visibility }) {
      for (const event of outbox) {
        if (visibleTo(event, visibility) &&
            await mobilityEventId(visibility.staffId, event, opaqueIdKey) === eventId) return event;
      }
      return null;
    },
    async isCurrentlyAssigned({ bookingId, driverId }) {
      return assignments.get(bookingId) === driverId;
    },
    async hasAcknowledgement(keyPart) {
      return acknowledgements.has(ackKey(keyPart));
    },
    async acknowledgeOnce(keyPart) {
      const keyValue = ackKey(keyPart);
      if (acknowledgements.has(keyValue)) return false;
      acknowledgements.set(keyValue, { ...keyPart });
      return true;
    },
    async findOwnMobilityIntent({ requestId, customerId }) {
      const intent = intents.get(requestId);
      return intent?.ownerId === customerId ? intent : null;
    }
  };
}

function setup({ staff = { id: 'admin-1', role: 'admin', verified: true },
  customer = { customerId: 'customer-1' }, repository = syntheticRepository(),
  environment = { mobilityDeliveryEnabled: true, opaqueIdKey },
  now = () => 1_800_000_100 } = {}) {
  let currentStaff = staff;
  let currentCustomer = customer;
  const calls = { staff: 0, customer: 0 };
  const handler = createMobilityDeliveryHandler({
    environment,
    sessions: {
      async getAuthorizedStaffSession() {
        calls.staff++;
        return currentStaff;
      },
      async getAuthorizedCustomerSession() {
        calls.customer++;
        return currentCustomer;
      }
    },
    repository,
    now
  });
  return {
    handler,
    calls,
    repository,
    setStaff(value) { currentStaff = value; },
    setCustomer(value) { currentCustomer = value; }
  };
}

function get(path, origin = 'https://synthetic.invalid') {
  return new Request(`${origin}${path}`);
}

function post(path, body, origin = 'https://synthetic.invalid') {
  return new Request(`${origin}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });
}

async function readJson(response) {
  return response.json();
}

const intentId = '4d9b8f13-2d40-4da9-88c5-31ab16f77810';
const opaqueIdKey = 'synthetic-only-mobility-opaque-id-key-32-bytes-minimum';

test('disabled by default hides routes without checking sessions', async () => {
  const setupResult = setup({ environment: {} });
  const response = await setupResult.handler(get('/api/operator/mobility-events'));
  assert.equal(response.status, 404);
  assert.equal(setupResult.calls.staff, 0);
  const noKey = setup({ environment: { mobilityDeliveryEnabled: true } });
  assert.equal((await noKey.handler(get('/api/operator/mobility-events'))).status, 404);
  assert.equal(noKey.calls.staff, 0);
});

test('expired staff or customer sessions are rejected before repository access', async () => {
  const repository = syntheticRepository();
  let reads = 0;
  repository.listOutbox = async () => {
    reads++;
    return [];
  };
  repository.findOwnMobilityIntent = async () => {
    reads++;
    return null;
  };
  const ctx = setup({ repository });
  ctx.setStaff(null);
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 401);
  ctx.setCustomer(null);
  assert.equal((await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`))).status, 401);
  assert.equal(reads, 0);
});

test('admins see PII-free pages ordered by a stable key, not event time', async () => {
  const { handler } = setup();
  const first = await handler(get('/api/operator/mobility-events?limit=2'));
  assert.equal(first.status, 200);
  const firstBody = await readJson(first);
  assert.deepEqual(firstBody.events.map(event => event.kind), ['assigned', 'confirmed']);
  assert.ok(firstBody.nextCursor);
  assert.deepEqual(Object.keys(firstBody.events[0]).sort(), ['createdAt', 'id', 'kind']);
  assert.match(firstBody.events[0].id, /^mob1_[A-Za-z0-9_-]{43}$/);

  const second = await handler(get(
    `/api/operator/mobility-events?limit=2&cursor=${firstBody.nextCursor}`
  ));
  const secondBody = await readJson(second);
  assert.deepEqual(secondBody.events.map(event => event.kind), ['quoted', 'requested']);
  assert.ok(secondBody.nextCursor);

  const third = await handler(get(
    `/api/operator/mobility-events?limit=2&cursor=${secondBody.nextCursor}`
  ));
  const thirdBody = await readJson(third);
  assert.deepEqual(thirdBody.events.map(event => event.kind), ['accepted', 'cancelled']);
  assert.equal(thirdBody.nextCursor, null);
  assert.equal(new Set([
    ...firstBody.events,
    ...secondBody.events,
    ...thirdBody.events
  ].map(event => event.id)).size, outboxFixture.length);
  assert.doesNotMatch(JSON.stringify(firstBody), /booking_id|email|hash|B-0[1-4]/);

  const retry = await handler(get('/api/operator/mobility-events?limit=2'));
  assert.deepEqual((await readJson(retry)).events, firstBody.events);
  assert.equal((await handler(get('/api/operator/mobility-events?limit=51'))).status, 400);
  assert.equal((await handler(get('/api/operator/mobility-events?limit=1.5'))).status, 400);
});

test('driver is restricted to approved, verified assigned lifecycle events', async () => {
  const driver = { id: 'driver-1', role: 'driver', approved: true, verified: true };
  const assignments = new Map([['B-01', 'driver-1'], ['B-04', 'driver-2']]);
  const repository = syntheticRepository({ assignments });
  const ctx = setup({ staff: driver, repository });
  const response = await ctx.handler(get('/api/operator/mobility-events'));
  assert.equal(response.status, 200);
  assert.deepEqual((await readJson(response)).events.map(event => event.kind), [
    'assigned',
    'confirmed'
  ]);

  ctx.setStaff({ ...driver, approved: false });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 403);
  ctx.setStaff({ ...driver, verified: false });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 403);

  ctx.setStaff({ id: 'admin-1', role: 'admin', verified: false });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 403);
});

test('event identifiers are deterministic and scoped to recipient, booking, and kind', async () => {
  const event = outboxFixture[0];
  const sameKeyNewTimestamp = { ...event, created_at: event.created_at + 10 };
  assert.equal(await mobilityEventId('staff-a', event, opaqueIdKey),
    await mobilityEventId('staff-a', sameKeyNewTimestamp, opaqueIdKey));
  assert.notEqual(await mobilityEventId('staff-a', event, opaqueIdKey),
    await mobilityEventId('staff-b', event, opaqueIdKey));
  assert.notEqual(await mobilityEventId('staff-a', event, opaqueIdKey),
    await mobilityEventId('staff-a', { ...event, booking_id: 'B-other' }, opaqueIdKey));
  assert.notEqual(await mobilityEventId('staff-a', event, opaqueIdKey),
    await mobilityEventId('staff-a', { ...event, kind: 'quoted' }, opaqueIdKey));
  assert.notEqual(await mobilityEventId('staff-a', event, opaqueIdKey),
    await mobilityEventId('staff-a', event, `${opaqueIdKey}-rotated`));
});

test('ACKs are atomic/idempotent, do not mutate outbox, and disappear from pending feed', async () => {
  const outbox = structuredClone(outboxFixture);
  const repository = syntheticRepository({ outbox });
  const ctx = setup({ repository });
  const eventId = (await readJson(await ctx.handler(get('/api/operator/mobility-events'))))
    .events[0].id;
  const requests = Array.from({ length: 12 }, () =>
    ctx.handler(post('/api/operator/mobility-events/ack', { eventId })));
  const responses = await Promise.all(requests);
  assert.ok(responses.every(response => response.status === 200));
  assert.ok((await Promise.all(responses.map(readJson)))
    .every(body => body.acknowledged === true));
  assert.equal(repository.acknowledgements.size, 1);
  assert.deepEqual(outbox, outboxFixture);

  const remaining = await readJson(await ctx.handler(get('/api/operator/mobility-events')));
  assert.equal(remaining.events.some(event => event.id === eventId), false);
  assert.equal((await ctx.handler(post('/api/operator/mobility-events/ack', { eventId }))).status, 200);
  assert.equal(repository.acknowledgements.size, 1);
});

test('foreign, unknown, and permission-revoked ACKs are indistinguishable', async () => {
  const driver = { id: 'driver-1', role: 'driver', approved: true, verified: true };
  const assignments = new Map([['B-01', 'driver-1']]);
  const repository = syntheticRepository({ assignments });
  const ctx = setup({ staff: driver, repository });
  const ownEvent = (await readJson(await ctx.handler(get('/api/operator/mobility-events'))))
    .events[0];
  const foreignEventId = await mobilityEventId('other-driver', outboxFixture[1], opaqueIdKey);
  const foreign = await ctx.handler(post('/api/operator/mobility-events/ack', {
    eventId: foreignEventId
  }));
  const unknown = await ctx.handler(post('/api/operator/mobility-events/ack', {
    eventId: `mob1_${'A'.repeat(43)}`
  }));
  assert.equal(foreign.status, 404);
  assert.equal(unknown.status, 404);
  assert.deepEqual(await readJson(foreign), await readJson(unknown));

  assignments.delete('B-01');
  const revokedAck = await ctx.handler(post('/api/operator/mobility-events/ack', {
    eventId: ownEvent.id
  }));
  assert.equal(revokedAck.status, 404);
  const withdrawnFeed = await ctx.handler(get('/api/operator/mobility-events'));
  assert.deepEqual((await readJson(withdrawnFeed)).events, []);
  const revokedFeed = await ctx.handler(get(
    `/api/operator/mobility-events?cursor=${ownEvent.id}`
  ));
  assert.equal(revokedFeed.status, 400);
  assert.equal(repository.acknowledgements.size, 0);
});

test('intent lookup is UUID-v4-only, owner-scoped, uniform on absence, and minimal', async () => {
  const intents = new Map([[intentId, {
    id: intentId,
    ownerId: 'customer-1',
    status: 'requested',
    service: 'accessible',
    email: 'private@example.invalid',
    hash: 'private-hash'
  }]]);
  const ctx = setup({ repository: syntheticRepository({ intents }) });
  const own = await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`));
  assert.equal(own.status, 200);
  assert.deepEqual(await readJson(own), {
    id: intentId,
    status: 'requested',
    service: 'accessible'
  });

  ctx.setCustomer({ customerId: 'customer-2' });
  const foreign = await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`));
  const missing = await ctx.handler(get(
    '/api/customer/mobility-intents/54dbd7e0-25ae-4d32-9841-829cdcbf3d80'
  ));
  const invalid = await ctx.handler(get(
    '/api/customer/mobility-intents/not-a-uuid'
  ));
  assert.equal(foreign.status, 404);
  assert.equal(missing.status, 404);
  assert.deepEqual(await readJson(foreign), await readJson(missing));
  assert.equal(invalid.status, 404);
  assert.equal((await ctx.handler(get(
    '/api/customer/mobility-intents/54dbd7e0-25ae-1d32-9841-829cdcbf3d80'
  ))).status, 404);
});

test('ACK body is bounded and repository failures fail closed', async () => {
  const ctx = setup();
  const tooLarge = new Request('https://synthetic.invalid/api/operator/mobility-events/ack', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Content-Length': String(mobilityDeliveryContract.maxAckBodyBytes + 1)
    },
    body: JSON.stringify({ eventId: `mob1_${'A'.repeat(43)}` })
  });
  assert.equal((await ctx.handler(tooLarge)).status, 413);

  const brokenRepo = syntheticRepository();
  brokenRepo.listOutbox = async () => { throw new Error('synthetic failure'); };
  const broken = setup({ repository: brokenRepo });
  assert.equal((await broken.handler(get('/api/operator/mobility-events'))).status, 500);
});

test('synthetic private transport policy is allowlisted, same-origin, bounded, and offline', async () => {
  const barrierSecret = 'synthetic-only-barrier-secret';
  const allowed = new Set([
    'GET /api/operator/mobility-events',
    'POST /api/operator/mobility-events/ack',
    `GET /api/customer/mobility-intents/${intentId}`
  ]);
  const audit = [];
  let networkCalls = 0;
  const oldFetch = globalThis.fetch;
  globalThis.fetch = async () => { networkCalls++; throw new Error('network forbidden'); };
  const transport = ({ method, path, credential, principal, origin, targetOrigin,
    bodyBytes = 0 }) => {
    const staffAllowed = principal?.type === 'staff' &&
      ((principal.role === 'admin' && principal.verified === true) ||
        (principal.role === 'driver' &&
          principal.approved === true && principal.verified === true));
    const customerAllowed = principal?.type === 'customer' &&
      principal.authenticated === true;
    const routeAllowed =
      (path === '/api/operator/mobility-events' ||
        path === '/api/operator/mobility-events/ack') ? staffAllowed :
        (path === `/api/customer/mobility-intents/${intentId}` ? customerAllowed : false);
    const permitted = credential === barrierSecret &&
      origin === targetOrigin &&
      allowed.has(`${method} ${path}`) &&
      routeAllowed &&
      bodyBytes <= mobilityDeliveryContract.maxAckBodyBytes;
    audit.push({ method, path, status: permitted ? 204 : 404 });
    return permitted ? 204 : 404;
  };
  try {
    const base = {
      credential: barrierSecret,
        principal: { type: 'staff', role: 'admin', verified: true },
      origin: 'https://synthetic.invalid',
      targetOrigin: 'https://synthetic.invalid'
    };
    assert.equal(transport({ ...base, method: 'GET', path: '/api/operator/mobility-events' }), 204);
    assert.equal(transport({ ...base, method: 'POST', path: '/api/operator/mobility-events/ack' }), 204);
    assert.equal(transport({
      ...base,
      principal: { type: 'staff', role: 'driver', approved: true, verified: true },
      method: 'GET',
      path: '/api/operator/mobility-events'
    }), 204);
    assert.equal(transport({
      ...base,
      principal: { type: 'staff', role: 'driver', approved: false, verified: true },
      method: 'GET',
      path: '/api/operator/mobility-events'
    }), 404);
    assert.equal(transport({
      ...base,
      principal: { type: 'customer', authenticated: true },
      method: 'GET',
      path: `/api/customer/mobility-intents/${intentId}`
    }), 204);
    assert.equal(transport({ ...base, method: 'DELETE', path: '/api/operator/mobility-events' }), 404);
    assert.equal(transport({ ...base, method: 'OPTIONS', path: '/api/operator/mobility-events' }), 404);
    assert.equal(transport({
      ...base, origin: 'https://attacker.invalid',
      method: 'GET', path: '/api/operator/mobility-events'
    }), 404);
    assert.equal(transport({
      ...base, credential: '', method: 'GET', path: '/api/operator/mobility-events'
    }), 404);
    assert.equal(transport({
      ...base, method: 'POST', path: '/api/operator/mobility-events/ack',
      bodyBytes: mobilityDeliveryContract.maxAckBodyBytes + 1
    }), 404);
    assert.equal(transport({
      ...base, method: 'GET', path: '/api/operator/mobility-events?debug=1'
    }), 404);
    assert.equal(JSON.stringify(audit).includes(barrierSecret), false);
    assert.equal(networkCalls, 0);
  } finally {
    globalThis.fetch = oldFetch;
  }
});
