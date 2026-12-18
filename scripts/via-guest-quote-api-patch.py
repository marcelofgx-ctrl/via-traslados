"""Prepare exact active source for an additive quote capability; no deployment."""
import hashlib,pathlib,re,subprocess,sys
root=pathlib.Path(__file__).resolve().parent.parent
old,out=map(pathlib.Path,sys.argv[1:3])
live=old.read_text()
assert hashlib.sha256(live.encode()).hexdigest()=='e2c63e19a0391bdc0cdc1c55804a37ef9d713dc7fdadeb60baf5f4d81364425e','Active API source is not the reviewed guest confirmation release'
marker='\n;var __viaGuestAddonV1427 = '
assert live.count(marker)==1
prefix=live.split(marker)[0]
# Identify the existing original booking token check, not a parallel lifecycle.
pat=r'return\s+row\s*&&\s*equal2\(await\s+hash2\(token\),\s*row\.access_token_hash\)\s*\?\s*row\s*:\s*null\s*;'
matches=list(re.finditer(pat,prefix));assert len(matches)==1,('original token auth anchor count',len(matches))
m=matches[0]
context=prefix[max(0,m.start()-4200):m.start()]
assert "X-Booking-Token" in context and 'getBooking' in context and 'customerSession' in context
newprefix=prefix[:m.start()]+'return row && (equal2(await hash2(token), row.access_token_hash) || await __viaGuestAddonV1427.verifyGuestQuoteToken(req, env, id, token)) ? row : null;'+prefix[m.end():]
bundle=subprocess.check_output(['node','-e',"const e=require('esbuild');e.build({entryPoints:['backend/guest-live-adapter.js'],bundle:true,format:'iife',globalName:'__viaGuestAddonV1427',platform:'browser',target:'es2022',write:false,legalComments:'inline'}).then(r=>process.stdout.write(r.outputFiles[0].text))"],cwd=root).decode()
new=newprefix+'\n;'+bundle+'\nexport default __viaGuestAddonV1427.withGuestAccess(__viaGuestBaseV1427,scheduleMissingRoutes);\n'
out.write_text(new)
print('EXACT_GUEST_QUOTE_CANDIDATE',hashlib.sha256(new.encode()).hexdigest(),flush=True)
