// Keep the exact live Worker. Touch only the two passenger mail payloads and the outer guest wrapper.
const fs=require('node:fs'),assert=require('node:assert/strict'),acorn=require('acorn'),esbuild=require('esbuild');
const parse=s=>acorn.parse(s,{ecmaVersion:'latest',sourceType:'module'});
function walk(node,visit){
 if(!node||typeof node!=='object')return;
 if(node.type)visit(node);
 for(const child of Object.values(node)){
  if(Array.isArray(child))child.forEach(x=>walk(x,visit));else if(child?.type)walk(child,visit);
 }
}
function build(src){
 const ast=parse(src),edits=[];
 const raw=n=>src.slice(n.start,n.end);
 const one=(list,name)=>{assert.equal(list.length,1,name+' count '+list.length);return list[0]};
 const functions=re=>ast.body.filter(x=>x.type==='FunctionDeclaration'&&x.async&&re.test(x.id.name));
 const mail=functions(/^beginOtp\d*$/).filter(f=>raw(f).includes('api.resend.com/emails'));
 const notice=functions(/^sendTripNotice\d*$/).filter(f=>raw(f).includes('api.resend.com/emails'));
 assert(mail.length>0&&notice.length>0,'Expected existing OTP and trip mail functions, found '+mail.length+' and '+notice.length);
 const helpers='__viaPassengerLanguage123';
 assert(!src.includes(helpers));
 function replace(node,value){edits.push([node.start,node.end,value])}
 for(const f of mail){
   const objects=[];
   walk(f.body,n=>{
    if(n.type==='ObjectExpression'&&n.properties.some(p=>p.key?.name==='subject'&&p.value?.value==='Tu código de Vía Traslados'))objects.push(n);
   });
   const payload=one(objects,'OTP payload');
   const keys=payload.properties.map(p=>p.key?.name);
   assert.deepEqual(keys.sort(),['from','subject','text','to']);
   const code=[];
   walk(payload.properties.find(p=>p.key.name==='text').value,n=>{if(n.type==='Identifier'&&/^otp\d*$/.test(n.name))code.push(n.name)});
   assert.equal(f.params[0].type,'Identifier');
   replace(payload,helpers+'.otpCopy('+f.params[0].name+','+raw(payload)+','+one(code,'existing OTP')+')');
 }
 for(const f of notice){
   const calls=[];
   walk(f.body,n=>{if(n.type==='CallExpression'&&/^tripNoticeMessage\d*$/.test(n.callee.name))calls.push(n)});
   const call=one(calls,'trip message');
   const [env,row]=f.params;
   assert.equal(env.type,'Identifier');assert.equal(row.type,'Identifier');
   assert.equal(raw(call.arguments[1]),row.name);
   replace(call,'(await '+helpers+'.tripCopy('+env.name+','+row.name+','+raw(call)+'))');
 }
 const outer=one(ast.body.filter(n=>n.type==='ExportDefaultDeclaration'),'worker export');
 assert.equal(raw(outer.declaration),'__viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes)');
 replace(outer.declaration,helpers+'.withLanguage('+raw(outer.declaration)+')');
 const lib=esbuild.buildSync({entryPoints:['backend/passenger-language.mjs'],bundle:true,format:'iife',globalName:helpers,platform:'browser',target:'es2022',write:false}).outputFiles[0].text;
 let out=src;
 for(const [start,end,value] of edits.sort((a,b)=>b[0]-a[0]))out=out.slice(0,start)+value+out.slice(end);
 out=';'+lib+'\n'+out;
 parse(out);
 console.log('VERIFIED_PAYLOAD_TRANSFORMS',mail.length,notice.length);
 return out;
}
module.exports=build;
if(require.main===module)fs.writeFileSync(process.argv[3],build(fs.readFileSync(process.argv[2],'utf8')));
