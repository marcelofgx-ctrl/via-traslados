// Domain-separated encryption for CI artifacts in the public source repository.
// Uses existing high-entropy release credential, no new secret or public plaintext.
const fs=require('node:fs'),crypto=require('node:crypto'),path=require('node:path');
const [mode,input,output]=process.argv.slice(2);
const secret=process.env.VIA_ARTIFACT_KEY;
if(!secret||secret.length<24)throw Error('Missing protected release credential');
const magic=Buffer.from('VIA139E1'),info=Buffer.from('via/ci/encrypted-apk-artifact/v1');
function key(salt){return Buffer.from(crypto.hkdfSync('sha256',Buffer.from(secret),salt,info,32));}
const raw=fs.readFileSync(input);
let result;
if(mode==='encrypt'){
 const salt=crypto.randomBytes(32),nonce=crypto.randomBytes(12),cipher=crypto.createCipheriv('aes-256-gcm',key(salt),nonce);
 const header=Buffer.concat([magic,salt,nonce]);cipher.setAAD(header);
 const body=Buffer.concat([cipher.update(raw),cipher.final()]);
 result=Buffer.concat([header,cipher.getAuthTag(),body]);
}else if(mode==='decrypt'){
 if(raw.length<68||!raw.subarray(0,8).equals(magic))throw Error('Invalid encrypted envelope');
 const header=raw.subarray(0,52),decipher=crypto.createDecipheriv('aes-256-gcm',key(raw.subarray(8,40)),raw.subarray(40,52));
 decipher.setAAD(header);decipher.setAuthTag(raw.subarray(52,68));
 result=Buffer.concat([decipher.update(raw.subarray(68)),decipher.final()]);
}else throw Error('Unknown envelope mode');
fs.mkdirSync(path.dirname(output),{recursive:true});fs.writeFileSync(output,result,{mode:0o600});
