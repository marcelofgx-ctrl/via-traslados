import {chromium,webkit} from 'playwright';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
const root=path.resolve(process.argv[2]),out=path.resolve(process.argv[3]),hd=process.argv[4]==='hd';
fs.mkdirSync(out,{recursive:true});
const mime={'.html':'text/html; charset=utf-8','.js':'application/javascript','.mjs':'application/javascript','.css':'text/css','.jpg':'image/jpeg','.webp':'image/webp','.svg':'image/svg+xml','.json':'application/json','.webmanifest':'application/manifest+json'};
for(const engine of [chromium,webkit]){
 const browser=await engine.launch({headless:true});
 try{
  for(const [width,height] of [[393,844],[412,892]])for(const colorScheme of ['light','dark']){
   const ctx=await browser.newContext({viewport:{width,height},deviceScaleFactor:3,isMobile:true,hasTouch:true,colorScheme,locale:'es-UY',timezoneId:'America/Montevideo',serviceWorkers:'block'});
   let geoCalls=0;const unexpectedWrites=[];let syntheticBeacons=0;
   await ctx.exposeFunction('viaTestGeo',()=>{geoCalls++});
   await ctx.addInitScript(()=>Object.defineProperty(navigator,'geolocation',{value:{getCurrentPosition(){window.viaTestGeo()},watchPosition(){window.viaTestGeo()}}}));
   await ctx.route('**/*',async r=>{
    const u=new URL(r.request().url());
    if(u.origin!=='https://qa.test')return r.abort();
    if(r.request().method()!=='GET'){
     if(r.request().method()==='POST'&&u.pathname==='/api/via-traffic-view'){syntheticBeacons++;return r.fulfill({status:204,body:''});}
     unexpectedWrites.push(r.request().method()+' '+u.pathname);return r.fulfill({status:403,body:'QA synthetic only'});
    }
    let n=decodeURIComponent(u.pathname).replace(/^\/+/,'')||'index.html';
    const p=path.resolve(root,n);
    if(!p.startsWith(root+path.sep)||!fs.existsSync(p)||!fs.statSync(p).isFile())return r.fulfill({status:404,body:''});
    return r.fulfill({path:p,contentType:mime[path.extname(p)]||'application/octet-stream'});
   });
   const p=await ctx.newPage();
   await p.goto('https://qa.test/',{waitUntil:'domcontentloaded'});
   await p.locator('.via120-identity').waitFor({state:'visible'});
   assert.match(await p.locator('.via120-identity').textContent(),/Uruguay/);
   assert.equal(await p.locator('#via-visible-web-version').textContent(),process.env.VIA_WEB_VERSION||'V1.2.0');
   assert.equal(await p.evaluate(()=>devicePixelRatio),3);
   const photo=await p.evaluate(async hd=>{
    const shell=document.querySelector('.premium-shell');
    const bg=getComputedStyle(shell).backgroundImage;
    const src=hd?'via-home-pocitos-hd-v121.webp':'via-home-pocitos-v120.jpg';
    if(!bg.includes(src))throw Error('Unexpected hero image '+bg);
    const im=new Image();im.src=src;await im.decode();
    return {width:im.naturalWidth,height:im.naturalHeight,background:bg};
   },hd);
   assert.equal(photo.width,3000);assert.equal(photo.height,2000);
   console.log('NATIVE_HD_PHOTO',JSON.stringify(photo));

   assert.match(await p.locator('.via120-coverage').textContent(),/Montevideo · Punta del Este · Colonia · Maldonado/);
   assert.equal(await p.locator('.via120-categories').textContent(),'Aeropuertos · Puertos · Hoteles');
   assert.equal(await p.locator('.via120-title-lead').evaluate(e=>getComputedStyle(e).color),'rgb(255, 255, 255)');
   assert.equal(await p.locator('.via120-title-motion').evaluate(e=>getComputedStyle(e).color),'rgb(144, 242, 218)');
   for(const [selector,expected] of [['.via120-title-lead','rgb(255, 255, 255)'],['.via120-title-motion','rgb(144, 242, 218)'],['.home-intro p','rgb(255, 255, 255)']]){
    const style=await p.locator(selector).evaluate(e=>({fill:getComputedStyle(e).webkitTextFillColor,opacity:getComputedStyle(e).opacity}));
    assert.equal(style.fill,expected,'actual text paint '+selector);
    assert.equal(style.opacity,'1');
   }

   for(const id of ['home-origin','home-destination','location-shortcut','home-date','home-time','home-passengers','start-booking']){
    const el=p.locator('#'+id);assert.equal(await el.count(),1,id);
    const b=await el.boundingBox();assert(b&&b.x>=-1&&b.x+b.width<=width+1,id+' overflow '+JSON.stringify(b));
   }
   assert.deepEqual(await p.locator('#home-passengers option').evaluateAll(es=>es.map(e=>e.value)),['1','2','3','4']);
   const hint=p.locator('#via-home-location-hint-v31411');await hint.waitFor({state:'visible'});assert.equal((await hint.textContent()).trim(),'Mi ubicación');
   assert.equal(geoCalls,0);
   const logo=p.locator('.premium-brand'),selector=p.locator('.via120-languages'),bell=p.locator('.alert-link');
   const boxes=await Promise.all([logo,selector,bell].map(x=>x.boundingBox()));
   assert(boxes.every(b=>b&&b.x>=-1&&b.x+b.width<=width+1),'header overflow');
   assert(boxes[0].x+boxes[0].width<=boxes[1].x+1&&boxes[1].x+boxes[1].width<=boxes[2].x+1,'header overlap');
   await p.screenshot({path:path.join(out,engine.name()+'-'+width+'x'+height+'-'+colorScheme+'-ES.png'),fullPage:true,animations:'disabled'});
   await p.getByRole('button',{name:'English',exact:true}).click();
   assert.equal(await p.locator('.via120-title-motion').textContent(),'ride');
   assert.equal(await p.locator('.via120-categories').textContent(),'Airports · Ports · Hotels');
   assert.match(await p.locator('#start-booking').textContent(),/Request a ride/);
   await p.screenshot({path:path.join(out,engine.name()+'-'+width+'x'+height+'-'+colorScheme+'-EN.png'),fullPage:true,animations:'disabled'});
   await p.getByRole('button',{name:'Español',exact:true}).click();
   assert.equal(await p.locator('.via120-title-motion').textContent(),'traslado');
   assert.deepEqual(unexpectedWrites,[],'Unexpected operational write: '+JSON.stringify(unexpectedWrites));
   console.log('V120_SYNTHETIC_TELEMETRY',syntheticBeacons);
   const form=await p.locator('#start-booking').boundingBox(),nav=await p.locator('.reference-tabs').boundingBox();
   console.log('V120_HOME_LAYOUT',JSON.stringify({engine:engine.name(),width,height,colorScheme,form,nav,documentHeight:await p.evaluate(()=>document.documentElement.scrollHeight)}));
   if(width>=393&&height>=700)assert(form.y+form.height<=height+2&&nav.y+nav.height<=height+2,'normal mobile viewport must fit home controls');
   await ctx.close();
  }
 }finally{await browser.close()}
}
console.log('V120_HOME_QA_OK isolated Chromium/WebKit, ES/EN, location hint, controls and mobile geometry');