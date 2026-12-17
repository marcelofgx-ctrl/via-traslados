async function guestAccess(){
 if(isDemo()||customer())return false;
 try{const data=await request('/api/public/passenger-access',{cache:'no-store',signal:AbortSignal.timeout(5000)});return data?.guestAllowed===true&&!customer();}
 catch{return false;}
}
async function createGuest(payload){
 if(isDemo()||customer())throw Error('Usá el acceso de tu cuenta.');
 // Only these values are sent. Never include an email, verification token or account ID.
 const body=Object.fromEntries(['name','phone','origin','destination','date','time','passengers','bags','notes','consent','turnstileToken','originLocation','destinationLocation'].map(k=>[k,payload[k]]));
 const res=await request('/api/requests/guest',{method:'POST',body:JSON.stringify(body)});
 if(!/^VIA-[A-Z0-9-]+$/.test(res?.id||'')||!/^[a-f0-9]{64}$/.test(res?.access_token||'')||res.guest!==true)throw Error('Respuesta de solicitud inválida.');
 remember(res.id,res.access_token);return res;
}
