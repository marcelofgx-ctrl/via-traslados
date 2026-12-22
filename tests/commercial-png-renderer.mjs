// Local Chromium prototype. This is not a Cloudflare Worker renderer.
import {spawn} from 'node:child_process';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';

export async function openCommercialRenderer(executable='chromium'){
 const profile=await mkdtemp(join(tmpdir(),'via-commercial-render-'));
 const cleanup=()=>rm(profile,{recursive:true,force:true,maxRetries:5,retryDelay:100});
 const child=spawn(executable,['--headless=new','--no-sandbox','--disable-gpu','--disable-dev-shm-usage','--disable-background-networking','--host-resolver-rules=MAP * ~NOTFOUND','--remote-debugging-pipe','--user-data-dir='+profile,'about:blank'],{stdio:['ignore','ignore','ignore','pipe','pipe']});
 let sequence=0,buffer='',closed=false;
 const pending=new Map();
 const rejectAll=error=>{for(const p of pending.values()){clearTimeout(p.timer);p.reject(error)}pending.clear()};
 child.on('error',rejectAll);
 child.stdio[3].on('error',rejectAll);
 child.stdio[4].on('error',rejectAll);
 child.on('exit',()=>{closed=true;rejectAll(Error('Chromium exited'))});
 child.stdio[4].on('data',data=>{
  buffer+=data.toString();
  let end;while((end=buffer.indexOf('\0'))!==-1){
   const message=JSON.parse(buffer.slice(0,end));buffer=buffer.slice(end+1);
   const p=pending.get(message.id);if(!p)continue;
   pending.delete(message.id);clearTimeout(p.timer);
   if(message.error)p.reject(Error(message.error.message));else p.resolve(message.result);
  }
 });
 const call=(method,params={},sessionId)=>new Promise((resolve,reject)=>{
  if(closed)return reject(Error('Chromium exited'));
  const id=++sequence,timer=setTimeout(()=>{pending.delete(id);reject(Error('Chromium command timed out'))},30000);
  pending.set(id,{resolve,reject,timer});
  child.stdio[3].write(JSON.stringify({id,method,params,...(sessionId?{sessionId}:{})})+'\0');
 });
 try{
  const {targetId}=await call('Target.createTarget',{url:'about:blank'});
  const {sessionId}=await call('Target.attachToTarget',{targetId,flatten:true});
  await call('Page.enable',{},sessionId);
  await call('Network.enable',{},sessionId);
  await call('Network.setBlockedURLs',{urls:['http://*','https://*','file://*','ws://*','wss://*']},sessionId);
  await call('Emulation.setScriptExecutionDisabled',{value:true},sessionId);
  await call('Emulation.setDeviceMetricsOverride',{width:680,height:800,deviceScaleFactor:1,mobile:false},sessionId);
  const {frameTree}=await call('Page.getFrameTree',{},sessionId);
  return {
   async render(html,expectedImages=4){
    const renderHtml=html.replace('</head>','<style>h1{overflow-wrap:anywhere}</style></head>');
    if(renderHtml===html)throw Error('Missing presentation head');
    await call('Page.setDocumentContent',{frameId:frameTree.frame.id,html:renderHtml},sessionId);
    const ready=await call('Runtime.evaluate',{expression:"Promise.all([document.fonts.ready,...Array.from(document.images, i => i.decode())]).then(() => ({width:innerWidth,contentWidth:document.documentElement.scrollWidth,height:document.documentElement.scrollHeight,images:document.images.length}))",awaitPromise:true,returnByValue:true},sessionId);
    if(ready.exceptionDetails)throw Error('Presentation images could not be decoded');
    const {width,contentWidth,height,images}=ready.result.value;
    if(width!==680||contentWidth>width||height<1||height>4096||images!==expectedImages)throw Error(`Unexpected presentation: ${contentWidth}/${width}x${height}, ${images} images`);
    const result=await call('Page.captureScreenshot',{format:'png',captureBeyondViewport:true,clip:{x:0,y:0,width,height,scale:1}},sessionId);
    return {png:Buffer.from(result.data,'base64'),width,height};
   },
   async close(){if(!closed){const exited=new Promise(resolve=>child.once('exit',resolve));child.kill();await exited}await cleanup()}
  };
 }catch(error){child.kill();await cleanup();throw error}
}
