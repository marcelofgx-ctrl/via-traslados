import manifest from './manifest.json';
export default {async fetch(req,env){
 const u=new URL(req.url),name=u.pathname.slice(1),m=manifest[name];
 if(!Object.hasOwn(manifest,name))return new Response('Not found',{status:404});
 if(!['GET','HEAD'].includes(req.method))return new Response(null,{status:405,headers:{Allow:'GET, HEAD'}});
 const h=new Headers({'Content-Type':'application/vnd.android.package-archive','Content-Disposition':'attachment; filename="'+name+'"','Cache-Control':'public, max-age=86400, immutable','X-Content-Type-Options':'nosniff','Accept-Ranges':'bytes','ETag':'"'+m.sha+'"','X-APK-SHA256':m.sha});
 let start=0,end=m.size-1,status=200;
 const range=req.headers.get('Range'),ifRange=req.headers.get('If-Range');
 if(range&&(!ifRange||ifRange===h.get('ETag'))){
   const r=/^bytes=(\d*)-(\d*)$/.exec(range);
   if(!r||(!r[1]&&!r[2]))return new Response(null,{status:416,headers:{'Content-Range':'bytes */'+m.size}});
   if(!r[1]){const suffix=Number(r[2]);start=Math.max(0,m.size-suffix)}else{start=Number(r[1]);if(r[2])end=Math.min(end,Number(r[2]))}
   if(!Number.isSafeInteger(start)||!Number.isSafeInteger(end)||start<0||start>end||start>=m.size)return new Response(null,{status:416,headers:{'Content-Range':'bytes */'+m.size}});
   status=206;h.set('Content-Range','bytes '+start+'-'+end+'/'+m.size);
 }
 h.set('Content-Length',String(end-start+1));
 if(req.method==='HEAD')return new Response(null,{status,headers:h});
 let i=Math.floor(start/m.chunk),position=start;
 const stream=new ReadableStream({async pull(controller){
   if(position>end){controller.close();return}
   try{
     const part=m.parts[i],url=new URL('/'+part,u);
     const response=await env.ASSETS.fetch(new Request(url,{method:'GET'}));
     if(!response.ok)throw new Error('Unavailable APK part');
     const buffer=new Uint8Array(await response.arrayBuffer());
     if(buffer.length!==Math.min(m.chunk,m.size-i*m.chunk))throw new Error('Invalid part length');
     const from=position-i*m.chunk,to=Math.min(buffer.length,end-i*m.chunk+1);
     controller.enqueue(buffer.subarray(from,to));position=i*m.chunk+to;i++;
     if(position>end)controller.close();
   }catch(e){controller.error(e)}
 }});
 return new Response(stream,{status,headers:h});
}};