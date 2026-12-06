// Exact production source patch, only assignment eligibility; no deployment.
import fs from 'node:fs';import crypto from 'node:crypto';import {createRequire} from 'node:module';
const require=createRequire(import.meta.url),acorn=require('/tmp/via-source-ast/node_modules/acorn'),walk=require('/tmp/via-source-ast/node_modules/acorn-walk');
const live=fs.readFileSync('/tmp/via-live-api.mjs','utf8');
const sha=s=>crypto.createHash('sha256').update(s).digest('hex');
if(sha(live)!=='92860569d756721a45c0d11088aa66c7544289e619af92a3417eb7900796db18')throw Error('Source changed; stop');
const ast=acorn.parse(live,{ecmaVersion:'latest',sourceType:'module'}),staff=[];
walk.simple(ast,{FunctionDeclaration(n){if(/^staffRoutes\d*$/.test(n.id?.name))staff.push(n)}});
const target=staff.sort((a,b)=>a.start-b.start).at(-1);
if(target.id.name!=='staffRoutes22222222222222222')throw Error('Unexpected route dispatch');
const edits=[];
walk.simple(target.body,{Literal(n){
 if(typeof n.value!=='string'||!n.value.includes('staff_users u')||!n.value.includes("u.role='driver'")||!n.value.includes("u.status='approved'"))return;
 const v=n.value;
 const assignment=(v.includes('u.display_name,u.status,c.email_verified_at,c.phone,v.license_plate')&&v.includes('ORDER BY u.display_name'))||
 (v.includes('SELECT u.id,c.email_verified_at,v.passenger_capacity,v.luggage_capacity')&&v.includes('WHERE u.id=?'))||
 (v.includes('AND EXISTS(SELECT 1 FROM staff_users u JOIN staff_contacts c')&&v.includes('c.email_verified_at IS NOT NULL'));
 if(!assignment)return;
 edits.push({start:n.start,end:n.end,old:live.slice(n.start,n.end),next:JSON.stringify(v.replace("u.role='driver'","u.role IN ('admin','driver')"))});
}});
console.log('ASSIGNMENT_SQL_PATCH_COUNT',edits.length);
if(edits.length!==3)throw Error('Expected three guarded assignment filters; inspect exact live implementation');
let candidate=live;
for(const e of edits.sort((a,b)=>b.start-a.start))candidate=candidate.slice(0,e.start)+e.next+candidate.slice(e.end);
acorn.parse(candidate,{ecmaVersion:'latest',sourceType:'module'});
fs.writeFileSync('/tmp/via-v121-candidate.mjs',candidate);
console.log('ASSIGNMENT_ONLY_PATCH_SHA256',sha(candidate));
