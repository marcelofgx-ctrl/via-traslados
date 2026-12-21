const assert=require('node:assert/strict'),fs=require('node:fs'),acorn=require('acorn'),esbuild=require('esbuild');
const parse=src=>acorn.parse(src,{ecmaVersion:'latest',sourceType:'module'});
function build(src){
 const ast=parse(src),edits=[];
 const functions=ast.body.filter(n=>n.type==='FunctionDeclaration');
 const raw=n=>src.slice(n.start,n.end);
 const drains=functions.filter(n=>n.id.name==='drainBookingMail');
 assert.equal(drains.length,1);
 const drain=drains[0];
 assert(drain.async&&drain.params.length===1&&raw(drain).includes('trip_status_mail')&&raw(drain).includes('commercial_gmail_token')&&raw(drain).includes('bookingMail('));
 assert(functions.some(n=>n.id.name==='bookingMail'));
 assert(!src.includes('__viaGmail1433')&&!src.includes('via_passenger_receipts'));
 edits.push([drain.body.start,drain.body.end,'{return __viaGmail1433.drain('+drain.params[0].name+',bookingMail);}']);
 const routes=functions.filter(n=>/^commercialRoutes\d*$/.test(n.id.name)&&raw(n).includes('commercial_gmail_outbox')&&raw(n).includes('consent')&&raw(n).includes('ENVIAR'));
 assert(routes.length>0,'No consent-guarded Gmail integration');
 for(const route of routes){
   assert(route.async&&route.params.length>=7&&route.params.length<=8);
   // Keep the exact caller, actor, session, founder and QA flags. OAuth and preview remain unchanged.
   const path=route.params[2].name;
   assert(path&&route.params.slice(0,7).every(p=>p.type==='Identifier'));
   const at=route.body.start+1;
   edits.push([at,at,'if('+path+'==="/api/admin/commercial-mail/status"||'+path+'==="/api/admin/commercial-mail/send"||'+path+'==="/api/admin/commercial-mail/draft")return __viaGmail1433.commercialRoutes(...arguments);\n']);
 }
 const exports=ast.body.filter(n=>n.type==='ExportDefaultDeclaration');
 assert.equal(exports.length,1);
 const exp=exports[0].declaration;
 assert.equal(raw(exp),'__viaPassengerLanguage123.withLanguage(__viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes))');
 edits.push([exp.start,exp.end,'__viaGmail1433.wrap('+raw(exp)+')']);
 const lib=esbuild.buildSync({entryPoints:['backend/booking-mail-bridge.mjs'],bundle:true,format:'iife',globalName:'__viaGmail1433',platform:'browser',target:'es2022',write:false}).outputFiles[0].text;
 let out=src;
 for(const [a,b,c] of edits.sort((a,b)=>b[0]-a[0]))out=out.slice(0,a)+c+out.slice(b);
 out=';'+lib+'\n'+out;
 parse(out);
 console.log('GMAIL_EXISTING_QUEUE_AND_COMMERCIAL_ROUTES',drains.length,routes.length);
 return out;
}
module.exports=build;
if(require.main===module)fs.writeFileSync(process.argv[3],build(fs.readFileSync(process.argv[2],'utf8')));
