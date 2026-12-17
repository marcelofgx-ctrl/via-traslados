// Assemble a local QA candidate using the exact active Worker source. No deploy.
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),assert=require('node:assert/strict');
const acorn=require('acorn'),esbuild=require('esbuild');
const digest=s=>crypto.createHash('sha256').update(s).digest('hex');
async function prepare(source,out,expected){
 const s=fs.readFileSync(source,'utf8');assert.equal(digest(s),expected,'Active source hash differs from inventory');
 assert(!s.includes('__viaGuestBaseV1427')&&!s.includes('__viaGuestAddonV1427'));
 for(const marker of ['/api/admin/team','/api/public/status','/api/requests','/api/operator/requests','/api/app/version'])assert(s.includes(marker),marker);
 const ast=acorn.parse(s,{ecmaVersion:'latest',sourceType:'module'});
 const matches=[];
 for(const n of ast.body){
  if(n.type==='ExportDefaultDeclaration'){assert(!['ClassDeclaration','FunctionDeclaration'].includes(n.declaration.type));matches.push({start:n.start,end:n.declaration.start,replacement:'const __viaGuestBaseV1427 = '});}
  if(n.type==='ExportNamedDeclaration')for(const p of n.specifiers||[])if((p.exported.name||p.exported.value)==='default'){
   assert(!n.source&&p.local.type==='Identifier');
   const rest=n.specifiers.filter(x=>x!==p).map(x=>s.slice(x.start,x.end));
   matches.push({start:n.start,end:n.end,replacement:'const __viaGuestBaseV1427 = '+p.local.name+';'+(rest.length?'\nexport {'+rest.join(',')+'};':'')});
  }
 }
 assert.equal(matches.length,1,'Expected exactly one actual default export');
 const schedule=ast.body.filter(n=>n.type==='FunctionDeclaration'&&n.id?.name==='scheduleMissingRoutes');
 assert.equal(schedule.length,1,'Existing route scheduling function is not unique');
 const m=matches[0],prefix=s.slice(0,m.start),suffix=s.slice(m.end);
 const bundle=await esbuild.build({entryPoints:[path.resolve(__dirname,'../backend/guest-live-adapter.js')],bundle:true,format:'iife',globalName:'__viaGuestAddonV1427',platform:'browser',target:'es2022',write:false,legalComments:'inline'});
 const candidate=prefix+m.replacement+suffix+'\n;'+bundle.outputFiles[0].text+'\nexport default __viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes);\n';
 assert(candidate.slice(0,m.start)===prefix&&candidate.slice(m.start+m.replacement.length,m.start+m.replacement.length+suffix.length)===suffix);
 acorn.parse(candidate,{ecmaVersion:'latest',sourceType:'module'});fs.writeFileSync(out,candidate);
 return {baselineSha256:expected,candidateSha256:digest(candidate)};
}
module.exports={prepare};if(require.main===module){const [src,out,expected]=process.argv.slice(2);prepare(src,out,expected).then(x=>console.log(JSON.stringify(x)));}
