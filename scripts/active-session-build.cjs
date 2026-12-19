const fs=require('node:fs'),assert=require('node:assert/strict'),acorn=require('acorn'),esbuild=require('esbuild');
const parse=s=>acorn.parse(s,{ecmaVersion:'latest',sourceType:'module'});
function build(src){
 const ast=parse(src),edits=[],raw=n=>src.slice(n.start,n.end);
 assert(!src.includes('__viaActive1434')&&src.includes('__viaGmail1433.wrap('));
 for(const fn of ast.body.filter(f=>f.type==='FunctionDeclaration'&&/^staffPhoneRoutes\d*$/.test(f.id.name))){
  for(const branch of fn.body.body.filter(n=>n.type==='IfStatement'&&raw(n.test).includes('/api/staff/refresh'))){
   const body=branch.consequent.body;
   const lookup=body.find(n=>n.type==='VariableDeclaration'&&raw(n).includes('FROM staff_refresh_tokens r'));
   const insert=body.find(n=>n.type==='ExpressionStatement'&&raw(n).includes('INSERT INTO staff_sessions(token_hash,staff_id,expires_at)'));
   const denial=body[body.indexOf(lookup)+1];
   assert(lookup&&insert&&denial?.type==='IfStatement'&&raw(denial).includes('401')&&raw(lookup).includes('r.revoked_at IS NULL')&&raw(lookup).includes('r.expires_at>unixepoch()'));
   const payload=raw(branch).match(/(\w+)\.refreshToken\b/);
   assert(payload);
   const refresh=lookup.declarations[0].init.argument.callee.object.arguments[0];
   const run=insert.expression.argument,bind=run.callee.object;
   assert.equal(run.callee.property.name,'run');assert.equal(bind.callee.property.name,'bind');assert.equal(bind.arguments.length,3);
   const [hash,user,expires]=bind.arguments.map(raw);
   assert(raw(refresh).startsWith('await ')&&hash.startsWith('await ')&&user.endsWith('.id'));
   const query='__viaActive1434.issueActiveAccess('+fn.params[1].name+'.DB,'+raw(refresh)+','+user+','+hash+','+expires+')';
   edits.push([insert.start,insert.end,'if('+payload[1]+'.keepSession===true){if(!await '+query+')'+raw(denial.consequent)+'}else{'+raw(insert)+'}']);
  }
 }
 assert(edits.length>0,'Existing staff refresh handler not recognized');
 for(const [a,b,v] of edits.reverse())src=src.slice(0,a)+v+src.slice(b);
 const helper=esbuild.buildSync({entryPoints:['backend/active-session.mjs'],bundle:true,format:'iife',globalName:'__viaActive1434',platform:'browser',target:'es2022',write:false}).outputFiles[0].text;
 const out=';'+helper+'\n'+src;
 parse(out);console.log('Existing staff refresh handlers',edits.length);return out;
}
if(require.main===module)fs.writeFileSync(process.argv[3],build(fs.readFileSync(process.argv[2],'utf8')));
