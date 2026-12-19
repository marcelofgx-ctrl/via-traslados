import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../android-driver/app/src/main/java/uy/viatraslados/conductor/MainActivity.java',import.meta.url),'utf8');
const section=(start,end)=>{const i=source.indexOf(start),j=source.indexOf(end,i+start.length);assert.ok(i>=0&&j>i);return source.slice(i,j);};
test('cold start requires encrypted foreground authorization and fresh server approval',()=>{
 const start=section('public void onCreate(Bundle state)','protected void onNewIntent');
 assert.match(start,/if\(!resumeVerifiedAccount\(\)\)\{\s*loginScreen\(\);/);
 const resume=section('private boolean resumeVerifiedAccount()', 'private void applyVerifiedSession(');
 assert.match(resume,/!BuildConfig\.VIA_PRODUCTION\|\|staffToken!=null\|\|renewingSession/);
 assert.match(resume,/StaffSession\.foreground\(this\);\s*if\(saved==null\)return false;/);
 assert.match(resume,/renewForeground\(getApplicationContext\(\),saved,null\)/);
 assert.match(resume,/generation!=sessionGeneration\|\|staffToken!=null/);
 assert.match(resume,/!current\.actor\.equals\(saved.actor\)/);
 assert.match(resume,/if\(!result.ok\(\)\|\|!current.refresh.equals\(result.refresh\)\)\{\s*sessionRetryScreen\([^;]+;return;\s*\}\s*applyVerifiedSession/);
 assert.doesNotMatch(resume,/dashboard\(\)|fetchBookings\(|staffToken\s*=[^=]/);
 assert.doesNotMatch(start,/renewStaffSession\(/);
 assert.match(start,/BuildConfig\.VIA_PRODUCTION&&BiometricVault\.hasBinding\(this\)/);
 const deferred=section("private void maybeAutoBiometric()","private void biometricLogin()");
 assert.match(deferred,/!visible\|\|!hasWindowFocus\(\)/);
 assert.match(deferred,/sessionGeneration==generation\)biometricLogin\(\)/);
});
test('renewal and retry cannot unlock an unauthenticated UI',()=>{
 const renew=section('private void renewStaffSession(boolean login)','private void fetchBookings(boolean login)');
 assert.ok(renew.indexOf('if(staffToken==null){loginScreen();return;}')<renew.indexOf('StaffSession.read(this)'));
 const retry=section('private void sessionRetryScreen','private boolean resumeVerifiedAccount');
 assert.doesNotMatch(retry,/renewStaffSession\(/);
});
test('biometric callback rejects stale activity or session and requires a decrypted token',()=>{
 const bio=section('private void biometricLogin()','private void verifyEmailDialog');
 assert.match(bio,/biometricLoginPending\|\|staffToken!=null/);
 assert.match(bio,/generation!=sessionGeneration\|\|staffToken!=null/);
 assert.ok(bio.indexOf('if(refresh==null)')<bio.indexOf('signInPending();'));
});

const vault=readFileSync(new URL('../android-driver/app/src/main/java/uy/viatraslados/conductor/BiometricVault.java',import.meta.url),'utf8');
test('native password fallback completes both save and unlock exactly once',()=>{
 assert.match(vault,/\.setNegativeButton\("Usar contraseña",executor,\(d,w\)->cancelled.run\(\)\)/);
 assert.equal((vault.match(/completed.compareAndSet\(false,true\)/g)||[]).length,2);
 assert.equal((vault.match(/signal.cancel\(\);/g)||[]).length,2);
 assert.match(vault,/setAllowedAuthenticators\(/);
 assert.match(vault,/setUserAuthenticationRequired\(true\)/);
 assert.match(vault,/setUserAuthenticationParameters\(0,KeyProperties.AUTH_BIOMETRIC_STRONG\)/);
 assert.match(vault,/boolean stored=prefs\(activity\).edit\(\).*\.commit\(\)/);
 assert.match(vault,/boolean verified=stored&&hasSavedFor\(activity,account\)/);
 assert.match(vault,/finish.complete\(verified,verified\?/);
 assert.match(vault,/catch\(KeyPermanentlyInvalidatedException invalidated\)/);
});
test('biometric enrollment cannot silently be reused across accounts',()=>{
 assert.match(source,/belongsTo\(this,staffUserId\)/);
 assert.match(source,/!enrolledOwner.isEmpty\(\)&&!enrolledOwner.equals\(actor\)/);
 assert.match(vault,/putString\(OWNER,account\)/);
});

test('enrollment waits for modal dismissal, verifies persistence, and does not erase binding when locking',()=>{
 const enrollment=section('private void maybeLaunchBiometricEnrollment()','private boolean autoBiometricPending=');
 assert.match(enrollment,/!hasWindowFocus\(\)/);
 assert.match(enrollment,/biometricOfferDialog.isShowing\(\)/);
 assert.match(enrollment,/saved&&BiometricVault.hasSavedFor\(this,account\)/);
 assert.match(enrollment,/Huella vinculada correctamente/);
 assert.match(vault,/stillCurrent.getAsBoolean\(\)/);
 const lock=section('security.addView(settingsAction("lock","Bloquear acceso · conservar huella"','security.addView(settingsAction("lock","Cerrar sesión"');
 assert.match(lock,/StaffSession\.lockUi\(this\);loginScreen\(true\)/);
 assert.doesNotMatch(lock,/BiometricVault.clear|StaffSession.clear|logout-device/);
 const logout=section('private void closeStaffSession(boolean unlink)','private void loginScreen()');
 assert.match(logout,/keep=!unlink&&BiometricVault.belongsTo\(this,staffUserId\)/);
 assert.match(logout,/if\(!keep&&staffRefreshToken!=null\)payload.put\("refreshToken",staffRefreshToken\)/);
 assert.match(logout,/if\(!keep\)BiometricVault.clear/);
 assert.match(logout,/StaffSession.clear\(this\)/);
 assert.match(source,/closeStaffSession\(false\)/);
 assert.match(source,/closeStaffSession\(true\)/);
});

const session=readFileSync(new URL('../android-driver/app/src/main/java/uy/viatraslados/conductor/StaffSession.java',import.meta.url),'utf8');
test('legacy and locked credentials cannot unlock the UI, including after monitor renewal',()=>{
 assert.match(session,/optBoolean\("resumeUi",false\)/);
 assert.match(session,/saved!=null&&saved.resumeUi\?saved:null/);
 assert.match(session,/store\(c,s.actor,s.refresh,false\)/);
 assert.match(session,/store\(c,expected.actor,refresh,expected.resumeUi\)/);
 assert.match(session,/a.resumeUi==b.resumeUi/);
 assert.match(session,/!foreground&&cached!=null/);
 assert.match(session,/put\("keepSession",foreground&&expected.resumeUi\)/);
 assert.match(session,/!expected.actor.equals\(user.optString\("id"\)\)/);
 assert.match(session,/if\(!same\(expected,read\(c\)\)\)return failure\(409\)/);
});
test('temporary errors preserve the account and never unlock a dashboard offline',()=>{
 const retry=section('private void sessionRetryScreen','private boolean resumeVerifiedAccount');
 assert.match(retry,/else if\(!resumeVerifiedAccount\(\)\)loginScreen\(\)/);
 assert.doesNotMatch(retry,/dashboard\(\)/);
 assert.match(session,/error.optString\("error",""\).trim\(\).isEmpty\(\)\)return failure\(0\)/);
 assert.match(session,/catch\(Exception e\)\{return failure\(0\);\}/);
});
