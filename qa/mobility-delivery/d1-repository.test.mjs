import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { Worker } from 'node:worker_threads';
import { DatabaseSync } from 'node:sqlite';
import { createFixtureD1Repository, pendingQuery, acknowledgeQuery, intentQuery } from './d1-repository.js';
import { createMobilityDeliveryHandler } from './contract.js';

const secret = 'synthetic-only-mobility-opaque-id-key-32-bytes-minimum';
const requestId = '4d9b8f13-2d40-4da9-88c5-31ab16f77810';
const now = Math.floor(Date.now() / 1000);
globalThis.fetch = async () => { throw new Error('Network forbidden in synthetic tests'); };

function fixture() {
  const sqlite = new DatabaseSync(':memory:');
  sqlite.exec(readFileSync(new URL('./d1-fixture.sql', import.meta.url), 'utf8'));
  sqlite.exec(`
    INSERT INTO fixture_staff VALUES ('driver', 'driver', 1, 1, 0), ('admin', 'admin', 1, 1, 0);
    INSERT INTO fixture_staff_session VALUES
      ('driver-session', 'driver', ${now + 3600}, 0),
      ('admin-session', 'admin', ${now + 3600}, 0);
    INSERT INTO fixture_customer_session VALUES ('customer-session', 'customer', ${now + 3600}, 0);
    INSERT INTO fixture_booking VALUES ('A', 'driver'), ('B', 'driver'), ('C', 'other');
    INSERT INTO fixture_mobility_outbox VALUES
      ('A', 'assigned', 1800000000), ('B', 'confirmed', 1800000000), ('C', 'cancelled', 1799999999);
    INSERT INTO fixture_intent VALUES ('${requestId}', 'customer', 'VIA-SYNTHETIC-001', 'requested', 'hourly');
  `);
  const db = {
    prepare(sql) {
      return {
        bind(...args) {
          return {
            async all() {
              return { success: true, results: sqlite.prepare(sql).all(...args) };
            }
          };
        }
      };
    }
  };
  const staff = {
    id: 'driver', role: 'driver', approved: true, verified: true, isMaster: false,
    sessionId: 'driver-session', expiresAt: now + 3600
  };
  const customer = { customerId: 'customer', sessionId: 'customer-session', expiresAt: now + 3600 };
  function handler(currentStaff = staff, repository = createFixtureD1Repository(db)) {
    return createMobilityDeliveryHandler({
      environment: { mobilityDeliveryEnabled: true, opaqueIdKey: secret },
      sessions: {
        async getAuthorizedStaffSession() { return currentStaff; },
        async getAuthorizedCustomerSession() { return customer; }
      },
      repository
    });
  }
  return { sqlite, db, staff, handler, repository: createFixtureD1Repository(db) };
}

function get(path) {
  return new Request(`https://synthetic.invalid${path}`);
}

function ack(event) {
  return new Request('https://synthetic.invalid/api/operator/mobility-events/ack', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ eventId: event.id, bookingId: event.bookingId, kind: event.kind })
  });
}

const feedPath = '/api/operator/mobility-events';

test('cursor survives lost assignment, deleted anchor and previous ACK', async () => {
  for (const change of ['assignment', 'deletion', 'ack']) {
    const { sqlite, handler } = fixture();
    const handle = handler();
    const first = await (await handle(get(`${feedPath}?limit=1`))).json();
    assert.equal(first.events[0].bookingId, 'A');
    assert.ok(first.nextCursor);
    if (change === 'assignment') sqlite.exec("UPDATE fixture_booking SET driver_id = 'other' WHERE id = 'A'");
    if (change === 'deletion') sqlite.exec("DELETE FROM fixture_mobility_outbox WHERE booking_id = 'A'");
    if (change === 'ack') assert.equal((await handle(ack(first.events[0]))).status, 200);
    const second = await handle(get(`${feedPath}?limit=1&cursor=${first.nextCursor}`));
    assert.equal(second.status, 200, change);
    assert.deepEqual((await second.json()).events.map(event => event.bookingId), ['B']);
    sqlite.close();
  }
});

test('cursor is bound to recipient, role and session and rejects tampering', async () => {
  const { sqlite, handler, staff } = fixture();
  const first = await (await handler()(get(`${feedPath}?limit=1`))).json();
  const cursor = first.nextCursor;
  const replacement = cursor[0] === 'A' ? 'B' : 'A';
  for (const [actor, token] of [
    [staff, replacement + cursor.slice(1)],
    [{ ...staff, id: 'admin', role: 'admin', sessionId: 'admin-session' }, cursor],
    [{ ...staff, role: 'admin' }, cursor],
    [{ ...staff, sessionId: 'new-session' }, cursor]
  ]) {
    assert.equal((await handler(actor)(get(`${feedPath}?limit=1&cursor=${token}`))).status, 400);
  }
  sqlite.close();
});

test('real fixture pages restart after ACK and recover late out-of-order events', async () => {
  const { sqlite, handler } = fixture();
  const handle = handler();
  const first = await (await handle(get(`${feedPath}?limit=1`))).json();
  sqlite.exec(`
    INSERT INTO fixture_booking VALUES ('0-LATE', 'driver');
    INSERT INTO fixture_mobility_outbox VALUES ('0-LATE', 'assigned', 1);
  `);
  const next = await (await handle(get(`${feedPath}?limit=1&cursor=${first.nextCursor}`))).json();
  assert.deepEqual(next.events.map(event => event.bookingId), ['B']);
  assert.equal((await handle(ack(first.events[0]))).status, 200);
  const restarted = await (await handle(get(`${feedPath}?limit=1`))).json();
  assert.deepEqual(restarted.events.map(event => event.bookingId), ['0-LATE']);
  sqlite.close();
});

test('fixture pages more than one batch and bounds the output', async () => {
  const { sqlite, handler } = fixture();
  const booking = sqlite.prepare('INSERT INTO fixture_booking VALUES (?, ?)');
  const event = sqlite.prepare('INSERT INTO fixture_mobility_outbox VALUES (?, ?, ?)');
  for (let i = 0; i < 110; i++) {
    const id = `D${String(i).padStart(3, '0')}`;
    booking.run(id, 'driver');
    event.run(id, 'assigned', now);
  }
  const handle = handler();
  let cursor = null;
  const ids = [];
  do {
    const suffix = cursor ? `&cursor=${cursor}` : '';
    const response = await handle(get(`${feedPath}?limit=50${suffix}`));
    assert.equal(response.status, 200);
    const page = await response.json();
    assert.ok(page.events.length <= 50);
    ids.push(...page.events.map(row => row.bookingId));
    cursor = page.nextCursor;
  } while (cursor);
  assert.equal(ids.length, 112);
  assert.equal(new Set(ids).size, ids.length);
  assert.equal((await handle(get(`${feedPath}?limit=51`))).status, 400);
  sqlite.close();
});

test('master actor fails closed in handler and in repository even when disguised as admin', async () => {
  const { sqlite, handler, staff, repository } = fixture();
  const first = await (await handler()(get(feedPath))).json();
  for (const isMaster of [true, undefined]) {
    const master = { ...staff, role: 'admin', isMaster };
    assert.equal((await handler(master)(get(feedPath))).status, 403);
    assert.equal((await handler(master)(ack(first.events[0]))).status, 403);
  }
  sqlite.exec("UPDATE fixture_staff SET role='admin', is_master=1 WHERE id='driver'");
  const actor = { staffId: 'driver', sessionId: 'driver-session', role: 'admin' };
  assert.deepEqual(await repository.listPending({
    recipientKey: 'r', actor, after: null, limit: 2, maxWork: 256
  }), { rows: [], continuation: null });
  assert.equal(await repository.acknowledgeVisible({
    recipientKey: 'r', bookingId: 'A', kind: 'assigned', actor
  }), false);
  sqlite.close();
});

test('ACK checks current database authorization atomically across instances and is idempotent', async () => {
  const mutations = [
    "UPDATE fixture_staff SET approved=0 WHERE id='driver'",
    "UPDATE fixture_staff SET verified=0 WHERE id='driver'",
    "UPDATE fixture_staff SET is_master=1 WHERE id='driver'",
    "UPDATE fixture_staff SET role='admin' WHERE id='driver'",
    "UPDATE fixture_staff_session SET revoked=1 WHERE id='driver-session'",
    "UPDATE fixture_staff_session SET expires_at=0 WHERE id='driver-session'",
    "UPDATE fixture_booking SET driver_id='other' WHERE id='A'",
    "DELETE FROM fixture_mobility_outbox WHERE booking_id='A'"
  ];
  for (const mutation of mutations) {
    const { sqlite, db, handler } = fixture();
    const event = (await (await handler()(get(feedPath))).json()).events[0];
    const repository = createFixtureD1Repository(db);
    const original = repository.acknowledgeVisible;
    repository.acknowledgeVisible = async args => {
      sqlite.exec(mutation);
      return original(args);
    };
    assert.equal((await handler(undefined, repository)(ack(event))).status, 404, mutation);
    assert.equal(sqlite.prepare('SELECT count(*) AS n FROM fixture_mobility_event_ack').get().n, 0);
    sqlite.close();
  }
  const { sqlite, db, handler } = fixture();
  const one = handler(undefined, createFixtureD1Repository(db));
  const two = handler(undefined, createFixtureD1Repository(db));
  const event = (await (await one(get(feedPath))).json()).events[0];
  const responses = await Promise.all([one(ack(event)), two(ack(event)), one(ack(event))]);
  assert.deepEqual(responses.map(response => response.status), [200, 200, 200]);
  assert.equal(sqlite.prepare('SELECT count(*) AS n FROM fixture_mobility_event_ack').get().n, 1);
  assert.equal(sqlite.prepare('SELECT count(*) AS n FROM fixture_mobility_outbox').get().n, 3);
  assert.deepEqual((await (await two(get(feedPath))).json()).events.map(item => item.bookingId), ['B']);
  sqlite.close();
});

test('independent SQLite connections race on one atomic ACK statement', async () => {
  const dir = mkdtempSync(join(tmpdir(), 'mobility-ack-'));
  const file = join(dir, 'fixture.sqlite');
  const sqlite = new DatabaseSync(file);
  const workers = [];
  try {
    sqlite.exec(readFileSync(new URL('./d1-fixture.sql', import.meta.url), 'utf8'));
    sqlite.exec(`
      INSERT INTO fixture_staff VALUES ('driver', 'driver', 1, 1, 0);
      INSERT INTO fixture_staff_session VALUES ('s', 'driver', ${now + 3600}, 0);
      INSERT INTO fixture_booking VALUES ('A', 'driver');
      INSERT INTO fixture_mobility_outbox VALUES ('A', 'assigned', 1800000000);
    `);
    const gate = new SharedArrayBuffer(4);
    const source = `
      const { parentPort, workerData } = require('node:worker_threads');
      const { DatabaseSync } = require('node:sqlite');
      const db = new DatabaseSync(workerData.file);
      db.exec('PRAGMA busy_timeout=5000');
      parentPort.postMessage('ready');
      const gate = new Int32Array(workerData.gate);
      Atomics.wait(gate, 0, 0);
      try {
        const rows = db.prepare(workerData.query).all('r', 'A', 'assigned', 's', 'driver', 'driver');
        parentPort.postMessage({ count: rows.length });
      } catch (error) {
        parentPort.postMessage({ error: error.message });
      } finally { db.close(); }
    `;
    let ready = 0;
    let release;
    const started = new Promise(resolve => { release = resolve; });
    const done = Array.from({ length: 2 }, () => new Promise((resolve, reject) => {
      const worker = new Worker(source, { eval: true, workerData: { file, gate, query: acknowledgeQuery } });
      workers.push(worker);
      worker.on('error', reject);
      worker.on('message', value => {
        if (value === 'ready') {
          if (++ready === 2) release();
        } else if (value.error) reject(new Error(value.error));
        else resolve(value.count);
      });
    }));
    await started;
    Atomics.store(new Int32Array(gate), 0, 1);
    Atomics.notify(new Int32Array(gate), 0, 2);
    assert.deepEqual(await Promise.all(done), [1, 1]);
    assert.equal(sqlite.prepare('SELECT count(*) AS n FROM fixture_mobility_event_ack').get().n, 1);
    assert.equal(sqlite.prepare('SELECT count(*) AS n FROM fixture_mobility_outbox').get().n, 1);
  } finally {
    await Promise.all(workers.map(worker => worker.terminate()));
    sqlite.close();
    rmSync(dir, { recursive: true, force: true });
  }
});

test('SQL intent lookup is owner/session scoped and returns canonical ID only', async () => {
  const { sqlite, handler } = fixture();
  const handle = handler();
  const response = await handle(get(`/api/customer/mobility-intents/${requestId}`));
  assert.deepEqual(await response.json(), {
    id: 'VIA-SYNTHETIC-001', status: 'requested', serviceType: 'hourly'
  });
  sqlite.exec("UPDATE fixture_intent SET customer_id='other'");
  const foreign = await handle(get(`/api/customer/mobility-intents/${requestId}`));
  const absent = await handle(get('/api/customer/mobility-intents/54dbd7e0-25ae-4d32-9841-829cdcbf3d80'));
  assert.equal(foreign.status, 404);
  assert.deepEqual(await foreign.json(), await absent.json());
  sqlite.exec("UPDATE fixture_intent SET customer_id='customer'; UPDATE fixture_customer_session SET revoked=1");
  assert.equal((await handle(get(`/api/customer/mobility-intents/${requestId}`))).status, 404);
  sqlite.close();
});

test('query plans use indexed seeks and bounded windows progress past invisible events', async () => {
  const { sqlite, repository, handler } = fixture();
  const plan = (sql, args) => sqlite.prepare(`EXPLAIN QUERY PLAN ${sql}`).all(...args)
    .map(row => row.detail).join('\n');
  const pendingPlan = plan(pendingQuery, ['', '', 257, 'driver-session', 'driver', 'driver', 'r']);
  assert.match(pendingPlan, /SEARCH fixture_mobility_outbox USING PRIMARY KEY/);
  assert.match(pendingPlan, /SEARCH a USING PRIMARY KEY/);
  assert.match(plan(acknowledgeQuery, ['r', 'A', 'assigned', 'driver-session', 'driver', 'driver']),
    /SEARCH c USING PRIMARY KEY/);
  assert.match(plan(intentQuery, [requestId, 'customer', 'customer-session']), /SEARCH i USING PRIMARY KEY/);
  const insertBooking = sqlite.prepare('INSERT INTO fixture_booking VALUES (?, ?)');
  const insertEvent = sqlite.prepare('INSERT INTO fixture_mobility_outbox VALUES (?, ?, ?)');
  for (let i = 0; i < 260; i++) {
    const id = `X${String(i).padStart(3, '0')}`;
    insertBooking.run(id, 'other');
    insertEvent.run(id, 'assigned', now);
  }
  const result = await repository.listPending({
    recipientKey: 'r', actor: { staffId: 'driver', sessionId: 'driver-session', role: 'driver' },
    after: { bookingId: 'C', kind: 'cancelled', createdAt: 0 }, limit: 2, maxWork: 256
  });
  assert.deepEqual(result.rows, []);
  assert.equal(result.continuation.bookingId, 'X255');
  sqlite.exec("INSERT INTO fixture_booking VALUES ('Z-VISIBLE', 'driver'); INSERT INTO fixture_mobility_outbox VALUES ('Z-VISIBLE', 'assigned', 1)");
  const handle = handler();
  const first = await (await handle(get(`${feedPath}?limit=2`))).json();
  assert.deepEqual(first.events.map(event => event.bookingId), ['A', 'B']);
  assert.ok(first.nextCursor);
  assert.doesNotMatch(first.nextCursor, /X255|Z-VISIBLE/);
  const next = await (await handle(get(`${feedPath}?limit=2&cursor=${first.nextCursor}`))).json();
  assert.deepEqual(next.events.map(event => event.bookingId), ['Z-VISIBLE']);
  sqlite.close();
});

test('empty authorized page retains a confidential cursor and reaches a later own event', async () => {
  const { sqlite, handler } = fixture();
  sqlite.exec('DELETE FROM fixture_mobility_outbox; DELETE FROM fixture_booking');
  const addBooking = sqlite.prepare('INSERT INTO fixture_booking VALUES (?, ?)');
  const addEvent = sqlite.prepare('INSERT INTO fixture_mobility_outbox VALUES (?, ?, ?)');
  for (let i = 0; i < 300; i++) {
    const id = `SECRET-${String(i).padStart(3, '0')}`;
    addBooking.run(id, 'other');
    addEvent.run(id, 'assigned', now);
  }
  addBooking.run('Z-OWN', 'driver');
  addEvent.run('Z-OWN', 'assigned', now);
  const handle = handler();
  const first = await (await handle(get(`${feedPath}?limit=2`))).json();
  assert.deepEqual(first.events, []);
  assert.ok(first.nextCursor);
  const decoded = Buffer.from(first.nextCursor.split('.')[1], 'base64url').toString();
  assert.doesNotMatch(decoded, /SECRET-|bookingId/);
  const second = await handle(get(`${feedPath}?limit=2&cursor=${first.nextCursor}`));
  assert.equal(second.status, 200);
  const body = await second.json();
  assert.deepEqual(body.events.map(item => item.bookingId), ['Z-OWN']);
  assert.equal(body.nextCursor, null);
  sqlite.close();
});
