// Prepare only three exact, verified JS assets. Not a deployment script.
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto'),assert=require('node:assert/strict');
const ROOT=path.resolve(__dirname,'..');
const EXPECTED={'app.js':'00bae6d9040fcdb493a8a438c1a86180b753cdd2c2290c88040fb60e5db575cf','store.js':'68f180e9065797efa8f07fc3d7da47c5de7512c7ac7015bfa4bff95ac0ce8f5c','sw.js':'63a145d5703c3bbf17999619b3ee831263627819938ea9dad2f42a4b4b444c16'};
const hash=x=>crypto.createHash('sha256').update(x).digest('hex');
function one(s,a,b){assert.equal(s.split(a).length,2,'Unrecognized or repeated source anchor: '+a.slice(0,100));return s.replace(a,()=>b);}
function prepare(assets,output){
 assert.notEqual(path.resolve(assets),path.resolve(output));assert(!fs.existsSync(output),'Output must be new');
 const files={};for(const k of Object.keys(EXPECTED)){const b=fs.readFileSync(path.join(assets,k));assert.equal(hash(b),EXPECTED[k],k+' not the approved web revision');files[k]=b.toString('utf8');}
 const fragments=n=>fs.readFileSync(path.join(ROOT,'web/guest-access',n),'utf8');
 let a=files['app.js'],s=files['store.js'],sw=files['sw.js'];
 const phone=fs.readFileSync(path.join(ROOT,'backend/guest-phone.js'),'utf8').replace(/^export (?=function )/gm,'');
 a=one(a,' function changeStep(n){',phone+'\n'+fragments('identity.js')+'\n function changeStep(n){');
 a=one(a,"  ++viaContactAttempt;onBusy('to-contact',false);\n  // Cancel previous draft", "  guestReset();++viaContactAttempt;onBusy('to-contact',false);\n  // Cancel previous draft");
 a=one(a,"   ++identityEpoch; // Nunca navegar luego de una validación obsoleta.", "   ++identityEpoch; // Nunca navegar luego de una validación obsoleta.\n   if(guestBusy)return;\n   if(guestMode&&step===3){guestDraft=null;showGuestContact();return;}\n   if(guestMode)guestReset();");
 a=one(a,"    remembered();changeStep(2);loadCaptcha();\n   }catch{\n    if(epoch===identityEpoch){validatedToken=null;remembered();changeStep(2);loadCaptcha()}", "    await enterContactPolicy(epoch,attempt);\n   }catch{\n    if(epoch===identityEpoch){validatedToken=null;guestReset();remembered();changeStep(2);loadCaptcha()}");
 a=one(a,"   if(d.step!==1){remembered();loadCaptcha()}","   if(d.step!==1){await enterContactPolicy()}");
 a=one(a,"   if(changed){observedToken=next;validatedToken=null;++identityEpoch}","   if(changed){observedToken=next;validatedToken=null;++identityEpoch;if(guestMode){guestReset();draftMode='trip';if(!restoringDraft){remembered();changeStep(2);loadCaptcha();return;}}}");
 a=one(a,"   observedToken=next;validatedToken=null;++identityEpoch;clearDraft();draftMode='trip';","   if(guestMode)guestReset();observedToken=next;validatedToken=null;++identityEpoch;clearDraft();draftMode='trip';");
 a=one(a,"  event.preventDefault();if(step!==3)return;\n  const p=trip()", "  event.preventDefault();if(step!==3)return;\n  if(guestMode){await submitGuest();return;}\n  const p=trip()");
 a=one(a,"   if(widgetId!==null||!window.turnstile)return;", "   if(guestMode||widgetId!==null||!window.turnstile)return;");
 a=one(a,"  if(document.getElementById('via-turnstile-lib'))return;", "  const existing=document.getElementById('via-turnstile-lib');if(existing){existing.addEventListener('load',render,{once:true});return;}");
 s=one(s,'async function create(payload){',fragments('store.js')+'\nasync function create(payload){');
 s=one(s,'global.ViaStore={isDemo,startVerification,verifyCode,create,get,mine,list,operatorUpdate,','global.ViaStore={isDemo,startVerification,verifyCode,create,get,mine,list,operatorUpdate,guestAccess,createGuest,');
 sw=one(sw,"const VERSION='via-traslados-v1.2.1-prod-traffic-notice'","const VERSION='via-traslados-v1.2.1-guest-choice-qa2'");
 sw=one(sw,"['/app.js','/reference.js','/index.html']","['/app.js','/store.js','/reference.js','/index.html']");
 fs.mkdirSync(output,{recursive:true});fs.writeFileSync(path.join(output,'app.js'),a);fs.writeFileSync(path.join(output,'store.js'),s);fs.writeFileSync(path.join(output,'sw.js'),sw);
 return {'app.js':hash(a),'store.js':hash(s),'sw.js':hash(sw)};
}
module.exports={prepare,EXPECTED};if(require.main===module){const [src,out]=process.argv.slice(2);if(!src||!out)throw Error('Usage: node scripts/via-guest-web-patch.cjs verified-assets new-output');console.log(JSON.stringify(prepare(src,out),null,2));}
