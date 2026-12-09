const fs=require('node:fs');
const acorn=require(process.env.VIA_ACORN_PATH||'acorn');
const s=fs.readFileSync(process.argv[2],'utf8');
const ast=acorn.parse(s,{ecmaVersion:'latest',sourceType:'module'});
const matches=[];
for(const n of ast.body){
 if(n.type==='ExportDefaultDeclaration'){
  if(['FunctionDeclaration','ClassDeclaration'].includes(n.declaration.type))throw Error('Unexpected declaration; refuse patch');
  matches.push({kind:'direct',start:n.start,end:n.declaration.start});
 }
 if(n.type==='ExportNamedDeclaration'){
  for(const p of n.specifiers||[]){
   if((p.exported.name||p.exported.value)==='default'){
    if(n.source||p.local.type!=='Identifier')throw Error('Unexpected re-export');
    matches.push({kind:'alias',start:n.start,end:n.end,local:p.local.name,rest:n.specifiers.filter(x=>x!==p).map(x=>s.slice(x.start,x.end))});
   }
  }
 }
}
if(matches.length!==1)throw Error('Expected exactly one actual default export, found '+matches.length);
process.stdout.write(JSON.stringify(matches[0]));
