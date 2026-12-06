// Offline candidate construction only. Never uploads or modifies a Worker.
import fs from 'node:fs';
import crypto from 'node:crypto';
import {createRequire} from 'node:module';
const require=createRequire(import.meta.url);
const acorn=require('/tmp/via-source-ast/node_modules/acorn'),walk=require('/tmp/via-source-ast/node_modules/acorn-walk');
const live=fs.readFileSync('/tmp/via-live-api.mjs','utf8');
const digest=crypto.createHash('sha256').update(live).digest('hex');
if(digest!=='2f805de95f9665747c694d12a970d357ebf564463c317bf41d6343adecf41838')throw Error('Active source changed; re-inspect before integration');
const ast=acorn.parse(live,{ecmaVersion:'latest',sourceType:'module'});
const routes=[];walk.simple(ast,{FunctionDeclaration(n){if(/^staffRoutes\d*$/.test(n.id?.name))routes.push(n)}});
const target=routes.sort((a,b)=>a.start-b.start).at(-1);
if(target?.id.name!=='staffRoutes22222222222222222')throw Error('Unexpected staff route anchor');
const block=live.slice(target.start,target.end);
const prefix='  if (!path.startsWith("/api/admin/")) return null;';
const anchor=block.indexOf(prefix);if(anchor<0||block.indexOf(prefix,anchor+1)!==-1)throw Error('Ambiguous admin guard');
const identity=block.match(/const actor = await (identity\d+)\(req, env\);/);
const phone=block.match(/contact\.phone === (normalizeStaffPhone\d+)\(env\.VIA_FOUNDER_PHONE\)/);
const email=block.match(/actor\.email === (normalizeEmail\d+)\(env\.VIA_FOUNDER_EMAIL\)/);
if(!identity||!phone||!email)throw Error('Identity contract changed');
const newModule=fs.readFileSync('backend/operational-v121.js','utf8').replace(/^export /gm,'');
if(/\b(import|export)\s/.test(newModule))throw Error('Unexpected module syntax');
const hook=`  if (path === "/api/staff/trip-preparation" || path.startsWith("/api/staff/reservation-timeline/") || path === "/api/admin/operational-roster" || path === "/api/admin/reservation-center" || path.startsWith("/api/admin/reservation-center/")) {
    const viaActor = await ${identity[1]}(req, env);
    let viaFounder = false;
    if (viaActor && !viaActor.master && viaActor.id && viaActor.role === "admin" && env.VIA_FOUNDER_PHONE && env.VIA_FOUNDER_EMAIL) {
      try {
        const contact = await env.DB.prepare("SELECT phone,email_verified_at FROM staff_contacts WHERE staff_id=?").bind(viaActor.id).first();
        viaFounder = !!contact?.email_verified_at && contact.phone === ${phone[1]}(env.VIA_FOUNDER_PHONE) && viaActor.email === ${email[1]}(env.VIA_FOUNDER_EMAIL);
      } catch {}
    }
    return await __viaV121Operational(req, env, path, send, err2, viaActor, viaFounder) || err2("Ruta no disponible",404);
  }
`;
const offset=target.start+anchor;
const moduleCode='\nconst __viaV121Operational=(()=>{\n'+newModule+'\nreturn operationalRoutes;\n})();\n';
const candidate=live.slice(0,offset)+hook+live.slice(offset)+moduleCode;
const modified=acorn.parse(candidate,{ecmaVersion:'latest',sourceType:'module'});
const originalExport=ast.body.find(n=>n.type==='ExportDefaultDeclaration');
const newExport=modified.body.find(n=>n.type==='ExportDefaultDeclaration');
if(live.slice(originalExport.start,originalExport.end)!==candidate.slice(newExport.start,newExport.end))throw Error('Existing exported security/traffic wrapper changed');
if(candidate.slice(0,offset)+candidate.slice(offset+hook.length,candidate.length-moduleCode.length)!==live)throw Error('Non-additive live-source edit');
fs.writeFileSync('/tmp/via-v121-candidate.mjs',candidate);
console.log('ADDITIVE_PATCH_OK',target.id.name,'BASE',digest,'CANDIDATE',crypto.createHash('sha256').update(candidate).digest('hex'));
console.log('EXISTING_EXPORT_UNCHANGED');
