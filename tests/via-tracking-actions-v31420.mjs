import {chromium} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=process.argv[2], html=fs.readFileSync(path.join(root,'reserva.html'),'utf8');
const app=fs.readFileSync(path.join(root,'app.js'),'utf8');
const buttons=['cancel-btn','refresh-status'].map(id=>{const r=new RegExp('<button[^>]*id="'+id+'"[^>]*>[\\s\\S]*?</button>');const m=app.match(r);assert(m,id);return m[0]}).join('');
assert(html.includes('via-home-nav-v31420'));
const browser=await chromium.launch({headless:true});
try{
 for(const width of [320,360,430]){
  const page=await browser.newPage({viewport:{width,height:800},isMobile:true,hasTouch:true});
  await page.route('https://tracking.test/**',async r=>{
   const name=new URL(r.request().url()).pathname.slice(1)||'reserva.html';
   if(name==='reserva.html')return r.fulfill({contentType:'text/html',body:html.replace(/<script\\b[^>]*>[\\s\\S]*?<\\/script>/gi,'').replace('<p>Cargando la reserva...</p>','<div class="via-trip-summary"><div class="status-actions">'+buttons+'</div></div>')});
   if(name.endsWith('.css')&&fs.existsSync(path.join(root,name)))return r.fulfill({contentType:'text/css',body:fs.readFileSync(path.join(root,name))});
   return r.fulfill({status:404,body:''});
  });
  await page.goto('https://tracking.test/reserva.html');
  const home=page.getByRole('link',{name:'Inicio',exact:true});
  assert.equal(await home.count(),1);
  assert.equal(await home.getAttribute('href'),'./index.html');
  const cancel=page.locator('#cancel-btn'),refresh=page.locator('#refresh-status');
  for(const button of [cancel,refresh,home]){
   const box=await button.boundingBox();assert(box&&box.height>=44&&box.x>=0&&box.x+box.width<=width+1,JSON.stringify(box));
  }
  assert.equal(await cancel.evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(255, 241, 241)');
  assert.equal(await refresh.evaluate(e=>getComputedStyle(e).backgroundColor),'rgb(8, 102, 79)');
  assert.equal(await refresh.evaluate(e=>getComputedStyle(e).color),'rgb(255, 255, 255)');
  await page.close();
 }
 console.log('TRACKING_ACTIONS_OK 320/360/430 px, visible home, contrast, touch targets');
}finally{await browser.close()}
