"""Rebundle the reviewed guest adapter; preserve the exact existing Worker prefix and authorization."""
import hashlib,pathlib,subprocess,sys
root=pathlib.Path(__file__).resolve().parent.parent
old,out=map(pathlib.Path,sys.argv[1:3])
live=old.read_text()
assert hashlib.sha256(live.encode()).hexdigest()=='3f7c2a7f1ce35f2e2dad134a76eec1e6bf35d74e0db29e1ca6ade4f4a8a694aa','Unexpected production API source'
marker='\n;var __viaGuestAddonV1427 = '
assert live.count(marker)==1
prefix=live.split(marker)[0]
anchor='return row && (equal2(await hash2(token), row.access_token_hash) || await __viaGuestAddonV1427.verifyGuestQuoteToken(req, env, id, token)) ? row : null;'
assert prefix.count(anchor)==1
bundle=subprocess.check_output(['node','-e',"const e=require('esbuild');e.build({entryPoints:['backend/guest-live-adapter.js'],bundle:true,format:'iife',globalName:'__viaGuestAddonV1427',platform:'browser',target:'es2022',write:false,legalComments:'inline'}).then(r=>process.stdout.write(r.outputFiles[0].text))"],cwd=root).decode()
new=prefix+'\n;'+bundle+'\nexport default __viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes);\n'
assert new.split(marker)[0]==prefix
out.write_text(new)
print('EXACT_GUEST_LIFECYCLE_CANDIDATE',hashlib.sha256(new.encode()).hexdigest(),flush=True)
