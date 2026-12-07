import {test} from 'node:test';import assert from 'node:assert/strict';import {departureWindow} from '../backend/operational-v121.js';
test('rejects calendar and lead errors',()=>{for(const [d,t,l] of [['2026-02-30','10:00',30],['2026-12-29','24:00',30],['2026-12-29','10:00',null]])assert.equal(departureWindow(d,t,l),null)});
test('exact lead threshold and Uruguay time',()=>{const date='2026-12-29',time='10:00';assert.equal(departureWindow(date,time,30,Date.parse('2026-12-29T12:29:59Z')).early,true);assert.equal(departureWindow(date,time,30,Date.parse('2026-12-29T12:30:00Z')).early,false)});

test('dispatch may be open while ordinary completion is still premature',()=>{const date='2026-12-29',time='10:00',now=Date.parse('2026-12-29T12:50:00Z');assert.equal(departureWindow(date,time,30,now).early,false);assert.equal(departureWindow(date,time,0,now).early,true);assert.equal(departureWindow(date,time,0,Date.parse('2026-12-29T13:00:00Z')).early,false)});
