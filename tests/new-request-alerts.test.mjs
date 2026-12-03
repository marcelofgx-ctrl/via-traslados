import {test} from 'node:test';import assert from 'node:assert/strict';import {requestAlertAllowed,alertAdmin} from '../backend/new-request-alerts.js';
test('muted accounts never get new request alerts',()=>assert.equal(requestAlertAllowed({enabled:false,resumeAt:0},'2026-12-03 12:00:00'),false));
test('resume never replays requests created before or during silence',()=>{const t=Date.parse('2026-12-03T12:00:00Z')/1000;assert.equal(requestAlertAllowed({enabled:true,resumeAt:t},'2026-12-03 11:59:00'),false);assert.equal(requestAlertAllowed({enabled:true,resumeAt:t},'2026-12-03 12:01:00'),true);assert.equal(requestAlertAllowed({enabled:true,resumeAt:t},t+1),true)});
test('default on, existing accounts unchanged',()=>assert.equal(requestAlertAllowed({enabled:true,resumeAt:0},null),true));
test('anonymous admin route denied',async()=>assert.equal((await alertAdmin(new Request('https://test/api/admin/new-request-alerts'),{},'/api/admin/new-request-alerts')).status,403));
