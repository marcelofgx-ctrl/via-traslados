const fs=require('node:fs'),assert=require('node:assert/strict'),crypto=require('node:crypto');
const digest=s=>crypto.createHash('sha256').update(s).digest('hex');
function patchCanonicalStore(s){
 const old=String.raw`/\/reserva\.html$/`;
 const fixed=String.raw`/^\/reserva(?:\.html)?$/`;
 assert.equal(s.split(old).length,2,'Unexpected tracking route anchor');
 return s.replace(old,()=>fixed);
}
module.exports={patchCanonicalStore,digest};
if(require.main===module){
 const [input,output]=process.argv.slice(2),s=fs.readFileSync(input,'utf8');
 assert.equal(digest(s),'936b942191e715206122bfe540163914efc33efed197e7c6c6e1aace3810768e','Unexpected deployed store');
 fs.writeFileSync(output,patchCanonicalStore(s));
}
