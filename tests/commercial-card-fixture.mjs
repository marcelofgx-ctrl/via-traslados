import {readFileSync,readdirSync} from 'node:fs';
import {CARD_URL} from '../backend/commercial-cards.js';
const dir=new URL('../assets/commercial/card-parts/',import.meta.url);
export const cardBytes=Buffer.from(readdirSync(dir).filter(n=>n.endsWith('.b64')).sort().map(n=>readFileSync(new URL(n,dir),'ascii')).join(''),'base64');
export const cardFetch=async (url)=>{if(url!==CARD_URL)throw Error('Unexpected asset URL');return new Response(cardBytes,{headers:{'Content-Type':'application/pdf'}});};
