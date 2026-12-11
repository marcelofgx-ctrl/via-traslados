// Verify the actual release bytes via the same private-origin streaming code,
// using isolated local assets; never expose a probe in production.
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),assert=require('node:assert/strict');
(async()=>{
 const root=path.resolve(process.argv[2]),manifest=JSON.parse(fs.readFileSync(path.join(root,'manifest.json'),'utf8'));
 let source=fs.readFileSync(path.join(root,'worker.mjs'),'utf8');
 assert.ok(source.includes("import manifest from './manifest.json';"));
 assert.ok(source.includes("import { WorkerEntrypoint } from 'cloudflare:workers';"));
 source=source.replace("import manifest from './manifest.json';","const manifest="+JSON.stringify(manifest)+";").replace("import { WorkerEntrypoint } from 'cloudflare:workers';","class WorkerEntrypoint {constructor(env){this.env=env;}}");
 const mod=await import('data:text/javascript;base64,'+Buffer.from(source).toString('base64'));
 const env={ASSETS:{async fetch(req){const part=new URL(req.url).pathname.slice(1);assert.equal(path.basename(part),part);return new Response(fs.readFileSync(path.join(root,'assets',part)));}}};
 const internal=new mod.PrivateDownloads(env),base='https://via-traslados-apk-v129.marcelof-gx.workers.dev/';
 const names=Object.keys(manifest).filter(n=>manifest[n].private===true);
 assert.deepEqual(names.sort(),['via-traslados-conductor-v139-recovery4167.apk','via-traslados-conductor-v139.apk','via-traslados-conductor-v140-recovery4169.apk','via-traslados-conductor-v140.apk','via-traslados-conductor-v141-recovery4171.apk','via-traslados-conductor-v141.apk','via-traslados-conductor-v142-recovery4173.apk','via-traslados-conductor-v142.apk','via-traslados-conductor-v143-recovery4175.apk','via-traslados-conductor-v143.apk','via-traslados-conductor-v144-recovery4177.apk','via-traslados-conductor-v144.apk','via-traslados-conductor-v145-recovery4179.apk','via-traslados-conductor-v145.apk','via-traslados-conductor-v146-recovery4181.apk','via-traslados-conductor-v146.apk']);
 for(const name of names){
  const m=manifest[name];
  for(const method of ['GET','HEAD'])assert.equal((await mod.default.fetch(new Request(base+name,{method}),env)).status,404);
  for(const part of m.parts)assert.equal((await mod.default.fetch(new Request(base+part),env)).status,404);
  const resp=await internal.fetch(new Request(base+name));
  assert.equal(resp.status,200);assert.equal(resp.headers.get('X-APK-SHA256'),m.sha);assert.equal(resp.headers.get('Cache-Control'),'private, no-store');
  const hash=crypto.createHash('sha256');let size=0;for await(const chunk of resp.body){hash.update(chunk);size+=chunk.length;}
  assert.equal(size,m.size);assert.equal(hash.digest('hex'),m.sha);
  const range=await internal.fetch(new Request(base+name,{headers:{Range:'bytes=0-1023'}}));
  assert.equal(range.status,206);assert.equal((await range.arrayBuffer()).byteLength,1024);
  console.log('PRIVATE_ORIGIN_ACTUAL_BYTES_QA_OK',name,m.sha);
 }
})().catch(e=>{console.error(e.message);process.exitCode=1;});
