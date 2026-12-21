// Offline only: node scripts/patch-integrated-gmail-qa.cjs INPUT EXPECTED_SHA256 OUTPUT
// OUTPUT must not exist. This accepts only the recognized unminified integrated bundle;
// verify the result privately with the exact-worker harness before any further use.
const fs=require('node:fs'),crypto=require('node:crypto'),acorn=require('acorn');
const parse=src=>acorn.parse(src,{ecmaVersion:'latest',sourceType:'module'});
const changes=[
 ['if (typeof result.id !== "string" || !result.id) throw Error("Gmail result unconfirmed");','if (typeof result?.id !== "string" || !result.id.trim()) throw Error("Gmail result unconfirmed");'],
 ['if (current?.state === "sent" && current.gmail_id) return asDraft ?','if (current?.state === "sent" && typeof current.gmail_id === "string" && current.gmail_id.trim()) return asDraft ?'],
 ['await env.DB.prepare("UPDATE commercial_gmail_outbox SET state=\'sent\',gmail_id=? WHERE id=? AND state=\'sending\'").bind(asDraft ? "draft:" + result.id : result.id, claim.id).run();','const saved = await env.DB.prepare("UPDATE commercial_gmail_outbox SET state=\'sent\',gmail_id=? WHERE id=? AND state=\'sending\'").bind(asDraft ? "draft:" + result.id : result.id, claim.id).run();\n        if (!saved?.success || saved.meta?.changes !== 1) throw Error("Gmail outbox confirmation unpersisted");']
];
function patch(src,expected){
 const bytes=Buffer.isBuffer(src)?src:Buffer.from(src,'utf8');
 if(!/^[a-f0-9]{64}$/.test(expected)||crypto.createHash('sha256').update(bytes).digest('hex')!==expected)throw Error('Input SHA-256 mismatch');
 src=bytes.toString('utf8');
 if(!Buffer.from(src,'utf8').equals(bytes))throw Error('Input must be UTF-8');
 const ast=parse(src);
 const libs=ast.body.flatMap(n=>n.type==='VariableDeclaration'?n.declarations.filter(d=>d.id.type==='Identifier'&&d.id.name==='__viaGmail1433'):[]);
 if(libs.length!==1)throw Error('Expected one integrated Gmail bundle');
 const lib=libs[0].init,edits=[];
 if(lib?.type!=='CallExpression'||lib.arguments.length!==0||!['ArrowFunctionExpression','FunctionExpression'].includes(lib.callee.type)||lib.callee.body.type!=='BlockStatement')throw Error('Expected integrated Gmail IIFE');
 function add(oldValue,newValue,within){
  const scope=src.slice(within.start,within.end),at=scope.indexOf(oldValue);
  if(at<0||scope.indexOf(oldValue,at+1)!==-1)throw Error('Missing or ambiguous patch anchor');
  edits.push([within.start+at,within.start+at+oldValue.length,newValue]);
 }
 for(const [oldValue,newValue] of changes)add(oldValue,newValue,lib);
 const routes=ast.body.filter(n=>n.type==='FunctionDeclaration'&&/^commercialRoutes\d*$/.test(n.id.name)&&src.slice(n.start,n.end).includes('commercial_gmail_outbox')&&src.slice(n.start,n.end).includes('consent')&&src.slice(n.start,n.end).includes('ENVIAR'));
 if(!routes.length)throw Error('Expected commercial routes');
 const guards=new Set();
 for(const route of routes){
  if(!route.async||route.params.length<7||route.params.length>8||!route.params.slice(0,7).every(p=>p.type==='Identifier')||(route.params.length===8&&route.params[7].type!=='Identifier'&&!(route.params[7].type==='AssignmentPattern'&&route.params[7].left.type==='Identifier'&&route.params[7].right.type==='Literal'&&typeof route.params[7].right.value==='boolean')))throw Error('Unrecognized commercial route parameters');
  const path=route.params[2].name;
  const guard='if('+path+'==="/api/admin/commercial-mail/status"||'+path+'==="/api/admin/commercial-mail/send")return __viaGmail1433.commercialRoutes(...arguments);';
  const updated='if('+path+'==="/api/admin/commercial-mail/status"||'+path+'==="/api/admin/commercial-mail/send"||'+path+'==="/api/admin/commercial-mail/draft")return __viaGmail1433.commercialRoutes(...arguments);';
  const first=route.body.body[0];
  if(!first||first.start!==route.body.start+1||src.slice(first.start,first.end)!==guard)throw Error('Unexpected commercial route guard');
  add(guard,updated,route);
  guards.add(first.start+guard.indexOf('__viaGmail1433.commercialRoutes'));
 }
 function check(node){
  if(!node||typeof node!=='object'||node===lib)return;
  if(node.type==='MemberExpression'&&node.object.type==='Identifier'&&node.object.name==='__viaGmail1433'&&((!node.computed&&node.property.name==='commercialRoutes')||(node.computed&&(node.property.type!=='Literal'||node.property.value==='commercialRoutes')))&&!guards.has(node.start))throw Error('Unassociated commercial route guard');
  for(const value of Object.values(node))if(Array.isArray(value))value.forEach(check);else if(value&&typeof value==='object')check(value);
 }
 check(ast);
 let out=src;
 for(const [start,end,value] of edits.sort((a,b)=>b[0]-a[0]))out=out.slice(0,start)+value+out.slice(end);
 parse(out);
 return out;
}
module.exports=patch;
if(require.main===module){
 if(process.argv.length!==5)throw Error('Usage: INPUT EXPECTED_SHA256 OUTPUT');
 const [, ,input,expected,output]=process.argv;
 const result=patch(fs.readFileSync(input),expected);
 fs.writeFileSync(output,result,{flag:'wx',mode:0o600});
 console.log('Output SHA-256:',crypto.createHash('sha256').update(result).digest('hex'));
}
