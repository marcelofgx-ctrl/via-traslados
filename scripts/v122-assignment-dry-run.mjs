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
const relevant=[];
walk.ancestor(ast,{Literal(n,parents){
 if(typeof n.value!=='string')return;
 const v=n.value;
 if(!(/assignment-options|SELECT u\.id,c\.email_verified_at|SELECT u\.id,u\.display_name,u\.status,c\.email_verified_at|AND EXISTS\(SELECT 1 FROM staff_users u JOIN staff_contacts c/.test(v)))return;
 const fn=parents.filter(p=>p.type==='FunctionDeclaration'||p.type==='FunctionExpression'||p.type==='ArrowFunctionExpression').at(-1);
 relevant.push({fn:fn?.id?.name||fn?.type,start:n.start,sql:v.slice(0,1000)});
}});
console.log('ASSIGNMENT_CONTRACT',JSON.stringify(relevant.slice(-24)));
fs.writeFileSync('/tmp/via-v121-candidate.mjs',live);
console.log('TEST_UNMODIFIED_ACTIVE_SOURCE',sha(live));
