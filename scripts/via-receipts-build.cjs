const assert=require('node:assert/strict'),fs=require('node:fs'),acorn=require('acorn'),esbuild=require('esbuild');
const parse=src=>acorn.parse(src,{ecmaVersion:'latest',sourceType:'module'});
function build(src){
 const exports=parse(src).body.filter(n=>n.type==='ExportDefaultDeclaration');
 assert.equal(exports.length,1);
 const {start,end}=exports[0].declaration;
 const value=src.slice(start,end);
 assert.equal(value,'__viaPassengerLanguage123.withLanguage(__viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes))');
 assert(!src.includes('__viaPassengerReceipts')&&!src.includes('via_passenger_receipts'));
 const lib=esbuild.buildSync({entryPoints:['backend/passenger-receipts.mjs'],bundle:true,format:'iife',globalName:'__viaPassengerReceipts',platform:'browser',target:'es2022',write:false}).outputFiles[0].text;
 const out=';'+lib+'\n'+src.slice(0,start)+'__viaPassengerReceipts.withReceipts('+value+')'+src.slice(end);
 parse(out);
 return out;
}
module.exports=build;
if(require.main===module)fs.writeFileSync(process.argv[3],build(fs.readFileSync(process.argv[2],'utf8')));
