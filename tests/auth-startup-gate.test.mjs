import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
const source=readFileSync(new URL('../android-driver/app/src/main/java/uy/viatraslados/conductor/MainActivity.java',import.meta.url),'utf8');
const section=(start,end)=>{const i=source.indexOf(start),j=source.indexOf(end,i+start.length);assert.ok(i>=0&&j>i);return source.slice(i,j);};
test('fresh production UI starts on login and cannot silently restore a monitor session',()=>{
 const start=section('public void onCreate(Bundle state)','protected void onNewIntent');
 assert.match(start,/loginScreen\(\);\s*\/\/ The monitor/);
 assert.doesNotMatch(start,/renewStaffSession\(/);
 assert.match(start,/BuildConfig\.VIA_PRODUCTION&&BiometricVault\.hasSaved\(this\)&&BiometricVault\.supported\(this\)/);
 assert.match(start,/sessionGeneration==generation\)biometricLogin\(\)/);
});
test('renewal and retry cannot unlock an unauthenticated UI',()=>{
 const renew=section('private void renewStaffSession(boolean login)','private void fetchBookings(boolean login)');
 assert.ok(renew.indexOf('if(staffToken==null){loginScreen();return;}')<renew.indexOf('StaffSession.read(this)'));
 const retry=section('private void sessionRetryScreen','private void renewStaffSession');
 assert.doesNotMatch(retry,/renewStaffSession\(/);
});
test('biometric callback rejects stale activity or session and requires a decrypted token',()=>{
 const bio=section('private void biometricLogin()','private void verifyEmailDialog');
 assert.match(bio,/biometricLoginPending\|\|staffToken!=null/);
 assert.match(bio,/generation!=sessionGeneration\|\|staffToken!=null/);
 assert.ok(bio.indexOf('if(refresh==null)')<bio.indexOf('signInPending();'));
});
