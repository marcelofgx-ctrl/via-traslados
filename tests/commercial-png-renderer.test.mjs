import test from 'node:test';
import assert from 'node:assert/strict';
import {writeFile} from 'node:fs/promises';
import {createHash} from 'node:crypto';
import {commercialPreview} from '../backend/commercial-gmail.js';
import {commercialPngPresentation} from '../backend/commercial-png-presentation.js';
import {buildCommercialMime} from '../backend/commercial-transport.js';
import {cardBytes,cardFetch} from './commercial-card-fixture.mjs';
import {openCommercialRenderer} from './commercial-png-renderer.mjs';

test('local browser compares static artwork and measures the complete synthetic MIME flow', {skip:process.env.VIA_RENDER_QA!=='1',timeout:60000},async()=>{
 const start=performance.now(),renderer=await openCommercialRenderer();
 try{
  const normal=()=>commercialPreview({hotel:'Hotel Sintético Ñandú',email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
  const p=normal(),first=await renderer.render(p.html),cold=performance.now()-start;
  const warmStart=performance.now(),second=await renderer.render(p.html),warm=performance.now()-warmStart;
  const staticArtHtml=p.html.replace(/(<h1\b[^>]*>)[\s\S]*?(<\/h1>)/i,'$1Presentación comercial$2').replace(/<\/h1><p style="margin:0 0 12px">[^<]*<\/p>/,'</h1>');
  const staticRenderStart=performance.now(),staticArt=await renderer.render(staticArtHtml),staticArtRenderMs=performance.now()-staticRenderStart;
  const staticMessage=await commercialPngPresentation(p,staticArt.png,cardFetch);
  const staticEmailHtml=staticMessage.html.replace('cid:via-presentacion','data:image/png;base64,'+staticArt.png.toString('base64'));
  const staticEmail=await renderer.render(staticEmailHtml,1);
  const secondPreview=commercialPreview({hotel:'Hotel Costa Sintético',email:'qa2@example.invalid'},new Date('2026-12-22T09:00:00Z'));
  const secondMessage=await commercialPngPresentation(secondPreview,staticArt.png,cardFetch);
  assert.equal(staticMessage.assets[0].data,secondMessage.assets[0].data);
  assert.ok(staticEmailHtml.includes('Hotel Sintético Ñandú'));
  assert.ok(staticEmailHtml.includes('Buenas tardes'));
  assert.ok(!staticEmailHtml.includes('Les presentamos Vía Traslados, una propuesta pensada'));
  const cpuStart=process.cpuUsage(),rssStart=process.memoryUsage().rss,heapStart=process.memoryUsage().heapUsed;
  const fullFlow=[];
  let fullMime;
  for(let i=0;i<5;i++){
   const flowStart=performance.now();
   const message=await commercialPngPresentation(p,staticArt.png,cardFetch);
   fullMime=buildCommercialMime(message);
   fullFlow.push(performance.now()-flowStart);
  }
  const cpu=process.cpuUsage(cpuStart),rssEnd=process.memoryUsage().rss,heapEnd=process.memoryUsage().heapUsed;
  const long= commercialPreview({hotel:'旅館Á'.repeat(40),email:'qa@example.invalid'},new Date('2026-12-22T15:00:00Z'));
  const expanded=await renderer.render(long.html);
  assert.equal(first.width,680);assert.equal(first.png.readUInt32BE(16),680);assert.equal(first.png.readUInt32BE(20),first.height);
  assert.deepEqual(first.png,second.png);
  assert.ok(expanded.height>first.height);
  assert.equal(staticEmail.width,680);
  assert.equal(staticArt.png.readUInt32BE(16),680);
  assert.equal(staticEmail.png.readUInt32BE(16),680);
  assert.notEqual(createHash('sha256').update(first.png).digest('hex'),createHash('sha256').update(expanded.png).digest('hex'));
  assert.ok(staticMessage.html.includes('cid:via-presentacion'));assert.ok(!staticMessage.html.includes('cid:via-qr'));
  if(process.env.VIA_PNG_QA_DIR){
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-normal.png',first.png);
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-unicode.png',expanded.png);
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-static-art.png',staticArt.png);
   await writeFile(process.env.VIA_PNG_QA_DIR+'/commercial-static-email.png',staticEmail.png);
  }
  const sorted=[...fullFlow].sort((a,b)=>a-b);
  const pdf=staticMessage.assets.find(a=>a.mime==='application/pdf');
  const mimeEntity=Buffer.from(fullMime,'base64url');
  console.log(JSON.stringify({coldRenderMs:Math.round(cold),warmRenderMs:Math.round(warm),staticArtRenderMs:Math.round(staticArtRenderMs),staticPngBytes:staticArt.png.length,staticArtHeight:staticArt.height,staticEmailPngBytes:staticEmail.png.length,staticEmailHeight:staticEmail.height,personalizedHtmlBytes:Buffer.byteLength(staticMessage.html),pdfBytes:cardBytes.length,pdfBase64Bytes:pdf.data.length,assetsBase64Bytes:staticMessage.assets.reduce((n,a)=>n+a.data.length,0),mimeEntityBytes:mimeEntity.length,mimeGmailBase64urlBytes:fullMime.length,mimeFlowMs:{min:+sorted[0].toFixed(2),median:+sorted[2].toFixed(2),max:+sorted[4].toFixed(2)},mimeFlowCpuMs:+((cpu.user+cpu.system)/1000).toFixed(2),nodeRssDeltaBytes:rssEnd-rssStart,nodeHeapDeltaBytes:heapEnd-heapStart,nodeRssBytes:rssEnd,maxRssKiB:process.resourceUsage().maxRSS,originalPreviewPngBytes:first.png.length,unicodePngBytes:expanded.png.length,height:first.height,unicodeHeight:expanded.height}));
  assert.deepEqual(Buffer.from(pdf.data,'base64'),cardBytes);
  assert.equal((mimeEntity.toString('utf8').match(/Content-ID: </g)||[]).length,1);
  assert.equal((mimeEntity.toString('utf8').match(/Content-Type: application\/pdf/g)||[]).length,1);
 }finally{await renderer.close()}
});
