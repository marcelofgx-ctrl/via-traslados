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
    createdAt: event.created_at
  };
}

function compare(left, right) {
  return left.bookingId.localeCompare(right.bookingId) ||
    left.kind.localeCompare(right.kind) ||
    left.createdAt - right.createdAt;
}

function syntheticRepository({
  outbox = outboxFixture,
  assignments = new Map(),
  intents = new Map(),
  permissions = new Map(),
  revokedSessions = new Set()
} = {}) {
  const acknowledgements = new Map();
  const index = new Map(outbox.map(event => [`${event.booking_id}\u0000${event.kind}`, event]));
  const pendingByActor = new Map();
  const actorKey = actor => `${actor.staffId}\u0000${actor.role}`;
  const visibleTo = (event, actor) =>
    permissions.get(actor.staffId) !== false &&
    !revokedSessions.has(actor.sessionId) &&
    (actor.role === 'admin' ||
    (actor.role === 'driver' &&
      ['assigned', 'confirmed', 'cancelled'].includes(event.kind) &&
      assignments.get(event.booking_id) === actor.staffId));
  const ackKey = ({ recipientKey, bookingId, kind }) =>
    `${recipientKey}\u0000${bookingId}\u0000${kind}`;

  return {
    outbox,
    acknowledgements,
    registerActor(staff) {
      if (!staff?.id || !staff.role) return;
      const id = actorKey({ staffId: staff.id, role: staff.role });
      if (!pendingByActor.has(id)) {
        pendingByActor.set(id, [...outbox].sort((a, b) => compare(key(a), key(b))));
      }
    },
    insert(event) {
      outbox.push(event);
      index.set(`${event.booking_id}\u0000${event.kind}`, event);
      for (const pending of pendingByActor.values()) {
        pending.push(event);
        pending.sort((a, b) => compare(key(a), key(b)));
      }
    },
    async listPending({ after, limit, actor, maxWork }) {
      const pending = pendingByActor.get(actorKey(actor));
      if (!pending) throw new Error('Unregistered synthetic actor');
      let low = 0;
      let high = pending.length;
      let work = 0;
      while (low < high) {
        if (++work > maxWork) throw new Error('Synthetic query budget exhausted');
        const mid = Math.floor((low + high) / 2);
        if (after && compare(key(pending[mid]), after) <= 0) low = mid + 1;
        else high = mid;
      }
      const result = [];
      for (let i = low; i < pending.length && result.length < limit; i++) {
        if (++work > maxWork) throw new Error('Synthetic query budget exhausted');
        if (visibleTo(pending[i], actor)) result.push(pending[i]);
      }
      return result;
    },
    async findVisibleEvent({ bookingId, kind, actor }) {
      const event = index.get(`${bookingId}\u0000${kind}`);
      return event && visibleTo(event, actor) ? event : null;
    },
    async acknowledgeVisible(keyPart) {
      const event = index.get(`${keyPart.bookingId}\u0000${keyPart.kind}`);
      if (!event || !visibleTo(event, keyPart.actor)) return false;
      const keyValue = ackKey(keyPart);
      if (!acknowledgements.has(keyValue)) {
        acknowledgements.set(keyValue, { ...keyPart });
        const pending = pendingByActor.get(actorKey(keyPart.actor));
        if (pending) {
          const position = pending.indexOf(event);
          if (position !== -1) pending.splice(position, 1);
        }
      }
      return true;
    },
    async findOwnMobilityIntent({ requestId, customerId }) {
      const intent = intents.get(requestId);
      return intent?.ownerId === customerId ? intent : null;
    }
  };
}

function setup({ staff = { id: 'admin-1', role: 'admin', approved: true, verified: true },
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
        repository.registerActor?.(currentStaff);
        return currentStaff && { sessionId: 'staff-session', expiresAt: 1_900_000_000, isMaster: false, ...currentStaff };
      },
      async getAuthorizedCustomerSession() {
        calls.customer++;
        return currentCustomer && { sessionId: 'customer-session', expiresAt: 1_900_000_000, ...currentCustomer };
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
  repository.listPending = async () => {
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
  assert.equal((await ctx.handler(post('/api/operator/mobility-events/ack', {}))).status, 401);
  ctx.setStaff({
    id: 'admin-1', role: 'admin', approved: true, verified: true, expiresAt: 1_800_000_100
  });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 401);
  ctx.setCustomer(null);
  assert.equal((await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`))).status, 401);
  ctx.setCustomer({ customerId: 'customer-1', expiresAt: 1_800_000_099 });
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
  assert.deepEqual(Object.keys(firstBody.events[0]).sort(), ['bookingId', 'createdAt', 'id', 'kind']);
  assert.equal(firstBody.events[0].bookingId, 'B-01');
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
  assert.doesNotMatch(JSON.stringify(firstBody), /booking_id|email|hash/);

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
  ctx.setStaff({ id: 'admin-1', role: 'admin', approved: false, verified: true });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 403);
  ctx.setStaff({ id: 'master-1', role: 'master', approved: true, verified: true });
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
  const event = (await readJson(await ctx.handler(get('/api/operator/mobility-events')))).events[0];
  const ack = { eventId: event.id, bookingId: event.bookingId, kind: event.kind };
  const requests = Array.from({ length: 12 }, () =>
    ctx.handler(post('/api/operator/mobility-events/ack', ack)));
  const responses = await Promise.all(requests);
  assert.ok(responses.every(response => response.status === 200));
  assert.ok((await Promise.all(responses.map(readJson)))
    .every(body => body.acknowledged === true));
  assert.equal(repository.acknowledgements.size, 1);
  assert.equal([...repository.acknowledgements.values()][0].acknowledgedAt, 1_800_000_100);
  assert.deepEqual(outbox, outboxFixture);

  const remaining = await readJson(await ctx.handler(get('/api/operator/mobility-events')));
  assert.equal(remaining.events.some(item => item.id === event.id), false);
  assert.equal((await ctx.handler(post('/api/operator/mobility-events/ack', ack))).status, 200);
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
    eventId: foreignEventId, bookingId: ownEvent.bookingId, kind: ownEvent.kind
  }));
  const unknown = await ctx.handler(post('/api/operator/mobility-events/ack', {
    eventId: `mob1_${'A'.repeat(43)}`, bookingId: ownEvent.bookingId, kind: ownEvent.kind
  }));
  assert.equal(foreign.status, 404);
  assert.equal(unknown.status, 404);
  assert.deepEqual(await readJson(foreign), await readJson(unknown));

  assignments.delete('B-01');
  const revokedAck = await ctx.handler(post('/api/operator/mobility-events/ack', {
    eventId: ownEvent.id, bookingId: ownEvent.bookingId, kind: ownEvent.kind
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
    id: 'VIA-SYNTHETIC-001',
    ownerId: 'customer-1',
    status: 'requested',
    serviceType: 'hourly',
    email: 'private@example.invalid',
    hash: 'private-hash'
  }]]);
  const ctx = setup({ repository: syntheticRepository({ intents }) });
  const own = await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`));
  assert.equal(own.status, 200);
  assert.deepEqual(await readJson(own), {
    id: 'VIA-SYNTHETIC-001',
    status: 'requested',
    serviceType: 'hourly'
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
  ctx.setCustomer({ customerId: 'customer-1' });
  intents.get(intentId).status = 'assigned';
  assert.equal((await ctx.handler(get(`/api/customer/mobility-intents/${intentId}`))).status, 500);
});

test('late arrivals before a cursor are recovered by restarting after ACK', async () => {
  const outbox = [
    { booking_id: 'B-10', kind: 'assigned', created_at: 20 },
    { booking_id: 'B-20', kind: 'confirmed', created_at: 20 }
  ];
  const repository = syntheticRepository({ outbox });
  const ctx = setup({ repository });
  const first = await readJson(await ctx.handler(get('/api/operator/mobility-events?limit=1')));
  const event = first.events[0];
  repository.insert({ booking_id: 'B-01', kind: 'requested', created_at: 19 });
  const following = await readJson(await ctx.handler(get(
    `/api/operator/mobility-events?limit=1&cursor=${first.nextCursor}`
  )));
  assert.equal(following.events[0].bookingId, 'B-20');
  assert.equal((await ctx.handler(post('/api/operator/mobility-events/ack', {
    bookingId: event.bookingId, kind: event.kind, eventId: event.id
  }))).status, 200);
  const restarted = await readJson(await ctx.handler(get('/api/operator/mobility-events?limit=1')));
  assert.equal(restarted.events[0].bookingId, 'B-01');
});

test('multiple batches use bounded pending queries and indexed cursor lookups', async () => {
  const outbox = Array.from({ length: 125 }, (_, index) => ({
    booking_id: `B-${String(index).padStart(3, '0')}`,
    kind: 'assigned',
    created_at: 1_800_000_000
  }));
  const repository = syntheticRepository({ outbox });
  const listPending = repository.listPending;
  const findVisibleEvent = repository.findVisibleEvent;
  let queries = 0;
  let lookups = 0;
  repository.listPending = async args => {
    queries++;
    assert.ok(args.limit <= 51);
    assert.equal(args.maxWork, mobilityDeliveryContract.maxQueryWork);
    return listPending(args);
  };
  repository.findVisibleEvent = async args => {
    lookups++;
    return findVisibleEvent(args);
  };
  const ctx = setup({ repository });
  const ids = [];
  let cursor = null;
  do {
    const url = `/api/operator/mobility-events?limit=50${cursor ? `&cursor=${cursor}` : ''}`;
    const response = await ctx.handler(get(url));
    assert.equal(response.status, 200);
    const page = await readJson(response);
    ids.push(...page.events.map(event => event.id));
    cursor = page.nextCursor;
  } while (cursor);
  assert.equal(ids.length, 125);
  assert.equal(new Set(ids).size, 125);
  assert.equal(queries, 3);
  assert.equal(lookups, 0);
});

test('synthetic pending query fails closed when its work budget is exceeded', async () => {
  const outbox = Array.from({ length: 300 }, (_, index) => ({
    booking_id: `B-${String(index).padStart(3, '0')}`,
    kind: 'assigned',
    created_at: 1_800_000_000
  }));
  const repository = syntheticRepository({ outbox });
  const driver = { id: 'driver-1', role: 'driver', approved: true, verified: true };
  const ctx = setup({ staff: driver, repository });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 500);
});

test('shared instances revalidate visibility atomically during concurrent ACK', async () => {
  const assignments = new Map([['B-01', 'driver-1']]);
  const permissions = new Map();
  const revokedSessions = new Set();
  const repository = syntheticRepository({ assignments, permissions, revokedSessions });
  const driver = { id: 'driver-1', role: 'driver', approved: true, verified: true };
  const first = setup({ staff: driver, repository });
  const second = setup({ staff: driver, repository });
  const event = (await readJson(await first.handler(get('/api/operator/mobility-events')))).events[0];
  const ack = { bookingId: event.bookingId, kind: event.kind, eventId: event.id };
  const original = repository.acknowledgeVisible;
  repository.acknowledgeVisible = async args => {
    assignments.delete(event.bookingId);
    return original(args);
  };
  const responses = await Promise.all([
    first.handler(post('/api/operator/mobility-events/ack', ack)),
    second.handler(post('/api/operator/mobility-events/ack', ack))
  ]);
  assert.deepEqual(responses.map(response => response.status), [404, 404]);
  assert.equal(repository.acknowledgements.size, 0);
  assignments.set('B-01', 'driver-1');
  repository.acknowledgeVisible = async args => {
    permissions.set('driver-1', false);
    return original(args);
  };
  assert.equal((await first.handler(post('/api/operator/mobility-events/ack', ack))).status, 404);
  permissions.delete('driver-1');
  repository.acknowledgeVisible = async args => {
    revokedSessions.add(args.actor.sessionId);
    return original(args);
  };
  assert.equal((await first.handler(post('/api/operator/mobility-events/ack', ack))).status, 404);
  assert.equal(repository.acknowledgements.size, 0);
  revokedSessions.clear();
  repository.acknowledgeVisible = original;
  const retries = await Promise.all([
    first.handler(post('/api/operator/mobility-events/ack', ack)),
    second.handler(post('/api/operator/mobility-events/ack', ack))
  ]);
  assert.deepEqual(retries.map(response => response.status), [200, 200]);
  assert.equal(repository.acknowledgements.size, 1);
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
  brokenRepo.listPending = async () => { throw new Error('synthetic failure'); };
  const broken = setup({ repository: brokenRepo });
  assert.equal((await broken.handler(get('/api/operator/mobility-events'))).status, 500);
  brokenRepo.listPending = async () => Array.from({ length: 52 }, () => outboxFixture[0]);
  assert.equal((await broken.handler(get('/api/operator/mobility-events?limit=50'))).status, 500);
});

test('default clock records ACK and event timestamps in epoch seconds', async () => {
  const repository = syntheticRepository();
  const handler = createMobilityDeliveryHandler({
    environment: { mobilityDeliveryEnabled: true, opaqueIdKey },
    sessions: {
      async getAuthorizedStaffSession() {
        repository.registerActor({ id: 'admin-1', role: 'admin' });
        return {
          id: 'admin-1', role: 'admin', approved: true, verified: true, isMaster: false,
          sessionId: 'staff-session', expiresAt: Math.floor(Date.now() / 1000) + 60
        };
      }
    },
    repository
  });
  const before = Math.floor(Date.now() / 1000);
  const event = (await readJson(await handler(get('/api/operator/mobility-events')))).events[0];
  assert.equal(typeof event.createdAt, 'number');
  assert.equal((await handler(post('/api/operator/mobility-events/ack', {
    eventId: event.id, bookingId: event.bookingId, kind: event.kind
  }))).status, 200);
  const time = [...repository.acknowledgements.values()][0].acknowledgedAt;
  assert.ok(time >= before && time <= Math.floor(Date.now() / 1000));
});

test('session expiry during a repository read cannot release the result', async () => {
  let time = 1_800_000_100;
  const repository = syntheticRepository();
  const list = repository.listPending;
  repository.listPending = async args => {
    const result = await list(args);
    time++;
    return result;
  };
  const ctx = setup({
    repository,
    staff: {
      id: 'admin-1', role: 'admin', approved: true, verified: true, expiresAt: time + 1
    },
    now: () => time
  });
  assert.equal((await ctx.handler(get('/api/operator/mobility-events'))).status, 401);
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
      ((principal.role === 'admin' && principal.approved === true && principal.verified === true) ||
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
      principal: { type: 'staff', role: 'admin', approved: true, verified: true },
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
