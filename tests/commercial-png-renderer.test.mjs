import test from 'node:test';
import assert from 'node:assert/strict';
import {writeFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import {commercialPreview} from '../backend/commercial-gmail.js';
import {commercialPngPresentation} from '../backend/commercial-png-presentation.js';
import {buildCommercialMime} from '../backend/commercial-transport.js';
import {cardFetch} from './commercial-card-fixture.mjs';
import {openCommercialRenderer} from './commercial-png-renderer.mjs';

test('local browser renders synthetic preview dynamically', {skip:process.env.VIA_RENDER_QA!=='1',timeout:60000},async()=>{
 const start=performance.now(),renderer=await openCommercialRenderer();
 try{
  const normal=()=>commercialPreview({hotel:'Hotel Sintético Ñandú',email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
  const p=normal(),first=await renderer.render(p.html),cold=performance.now()-start;
  const warmStart=performance.now(),second=await renderer.render(p.html),warm=performance.now()-warmStart;
  const long= commercialPreview({hotel:'旅館Á'.repeat(40),email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
  const expanded=await renderer.render(long.html);
  assert.equal(first.width,680);assert.equal(first.png.readUInt32BE(16),680);assert.equal(first.png.readUInt32BE(20),first.height);
  assert.deepEqual(first.png,second.png);
  assert.ok(expanded.height>first.height);
  assert.notEqual(createHash('sha256').update(first.png).digest('hex'),createHash('sha256').update(expanded.png).digest('hex'));
  const message=await commercialPngPresentation(p,first.png,cardFetch),mime=buildCommercialMime(message);
  assert.ok(message.html.includes('cid:via-presentacion'));assert.ok(!message.html.includes('cid:via-qr'));
  if(process.env.VIA_PNG_QA_DIR){
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-normal.png',first.png);
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-unicode.png',expanded.png);
  }
  console.log(JSON.stringify({coldMs:Math.round(cold),warmMs:Math.round(warm),pngBytes:first.png.length,unicodePngBytes:expanded.png.length,height:first.height,unicodeHeight:expanded.height,mimeRawBytes:Buffer.from(mime,'base64url').length,mimeEncodedBytes:mime.length,nodeRssBytes:process.memoryUsage().rss}));
 }finally{await renderer.close()}
});
