import {readFileSync,readdirSync} from 'node:fs';
import {CARD_URL} from '../backend/commercial-cards.js';
const dir=new URL('../assets/commercial/card-parts/',import.meta.url);
export const cardBytes=Buffer.from(readdirSync(dir).filter(n=>n.endsWith('.b64')).sort().map(n=>readFileSync(new URL(n,dir),'ascii')).join(''),'base64');
export const cardFetch=async (url)=>{if(url!==CARD_URL)throw Error('Unexpected asset URL');return new Response(cardBytes,{headers:{'Content-Type':'application/pdf'}});};

export function withCardDB(env){
 const prepare=env.DB.prepare.bind(env.DB);
 env.DB.prepare=(sql)=>sql.startsWith('SELECT part,content_b64 FROM commercial_card_assets')?{bind(digest){return this},async all(){const data=cardBytes.toString('base64');return {results:Array.from({length:13},(_,part)=>({part,content_b64:data.slice(part*400000,(part+1)*400000)}))}}}:prepare(sql);
 return env;
}
