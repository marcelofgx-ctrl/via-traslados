import {chromium} from 'playwright';import assert from 'node:assert/strict';import fs from 'node:fs';import path from 'node:path';
const root=process.argv[2],b=await chromium.launch({headless:true});
const js=fs.readFileSync(path.join(root,'via-schedule-v31419.js'),'utf8'),css=fs.readFileSync(path.join(root,'via-schedule-v31419.css'),'utf8');
try{for(const width of [320,360,430]){
const p=await b.newPage({viewport:{width,height:780},isMobile:true,hasTouch:true,colorScheme:width===360?'dark':'light'});
await p.route('https://schedule.test/**',r=>r.fulfill({contentType:'text/html',body:'<html><head><meta name="viewport" content="width=device-width,initial-scale=1"></head><body data-page="booking"><div id="status-container"></div></body></html>'}));
await p.goto('https://schedule.test/reserva.html?id=VIA-TEST-SCHEDULE');
await p.addStyleTag({content:css});
await p.evaluate(()=>{const date=new Date(Date.now()+86400000*3).toISOString().slice(0,10);window.b={id:'VIA-TEST-SCHEDULE',status:'requested',canReschedule:true,scheduleRevision:0,date,time:'09:00'};window.calls=[];window.ViaStore={isDemo:()=>false,get:async()=>({...window.b}),reschedule:async(id,x)=>{window.calls.push(x);window.b={...window.b,...x,scheduleRevision:1}}};window.render=async()=>{const b=await window.ViaStore.get(window.b.id);document.getElementById('status-container').innerHTML='<section data-booking-status="'+b.status+'"></section><div class="via-trip-facts"><div><small>FECHA Y HORA</small><strong>'+b.date+' · '+b.time+'</strong></div><div><small>PERSONAS / VALIJAS</small></div></div><button id="refresh-status">Actualizar</button>';document.getElementById('refresh-status').onclick=window.render};window.addEventListener('via-updated',window.render)});
await p.addScriptTag({content:js});await p.evaluate(()=>window.render());const edit=p.getByRole('button',{name:'Modificar fecha y hora'});await edit.waitFor();await edit.click();const d=p.locator('dialog');await d.waitFor({state:'visible'});
assert(await d.evaluate(e=>e.getBoundingClientRect().width<=innerWidth-10));
await d.locator('input[type=time]').fill('11:30');await d.getByRole('button',{name:'Guardar cambios'}).click();await d.waitFor({state:'detached'});
assert.equal(await p.evaluate(()=>window.calls.length),1);assert.equal(await p.evaluate(()=>window.calls[0].scheduleRevision),0);assert.match(await p.locator('.via-trip-facts').textContent(),/11:30/);
await p.evaluate(()=>{window.b.status='quoted';window.b.canReschedule=false;return window.render()});await edit.waitFor({state:'detached'});
await p.close();
}console.log('SCHEDULE_WEB_OK: 320/360/430, edit, revision, save, refresh, quoted state lock');}finally{await b.close()}
