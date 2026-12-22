import {buildCommercialMedia,submitCommercialMedia} from './commercial-media-upload.mjs';

export default {async test(_,env){
 const assets={png:new Uint8Array(env.PNG),pdf:new Uint8Array(env.PDF)};
 const manifest=JSON.parse(env.MANIFEST);
 const preview={email:'qa@example.invalid',subject:'Vía Traslados | QA',html:'<a href="https://viatraslados.com">Cotizar</a>',text:'Hotel Sintético\n\nBuenas tardes,\n\nhttps://viatraslados.com'};
 const config={GMAIL_SENDER_EMAIL:'via.traslados.uy@gmail.com',GMAIL_CLIENT_ID:'synthetic',GMAIL_CLIENT_SECRET:'synthetic'};
 let count=0;
 const fetcher=async(url,options)=>{
  count++;
  if(url.includes('oauth2'))return new Response(JSON.stringify({access_token:'synthetic',scope:'https://www.googleapis.com/auth/gmail.compose'}));
  if(url.includes('openidconnect'))return new Response(JSON.stringify({email:config.GMAIL_SENDER_EMAIL,email_verified:true}));
  if(!url.includes('uploadType=media')||options.body.type!=='message/rfc822')throw Error('Unexpected mocked upload');
  return new Response(JSON.stringify({id:'synthetic-id'}));
 };
 let blob;
 for(let i=0;i<5;i++){
  blob=await buildCommercialMedia(preview,assets,manifest);
  const result=await submitCommercialMedia(config,'synthetic',blob,fetcher,!!(i%2));
  if(result.id!=='synthetic-id')throw Error('Missing confirmation');
 }
 if(count!==15)throw Error('Unexpected request count');
 console.log(JSON.stringify({iterations:5,mimeBytes:blob.size,pngFoldedBytes:assets.png.length,pdfFoldedBytes:assets.pdf.length,mockedCalls:count}));
}};
