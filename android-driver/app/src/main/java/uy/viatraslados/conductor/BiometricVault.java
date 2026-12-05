package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.Executor;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Sesión renovable encriptada y guardada detrás de Android Keystore.
 *
 * NUNCA guarda contraseña. No exporta huellas, claves AES ni refresh token sin cifrar.
 * Una clave AES con autenticación por operación exige una huella antes de cada descifrado.
 * El token guardado se puede revocar inmediatamente desde el backend.
 */
public final class BiometricVault {
    private static final String KEY_ALIAS = "via_traslados_staff_refresh_v1";
    private static final String STORAGE = "via_staff_biometric";
    private static final String DATA = "encrypted_refresh";
    private static final String IV = "initialization_vector";
    private static final String OWNER = "account_id";
    private static final String LAST_EVENT = "last_binding_event";
    private BiometricVault(){}

    public interface Callback {
        void complete(String token, String error);
    }
    public interface SaveCallback {
        void complete(boolean saved, String detail);
    }

    public static boolean supported(Activity activity) {
        if(Build.VERSION.SDK_INT < 28) return false;
        try {
            KeyguardManager keyguard=(KeyguardManager)activity.getSystemService(Context.KEYGUARD_SERVICE);
            if(keyguard==null||!keyguard.isDeviceSecure()) return false;
            if(Build.VERSION.SDK_INT >= 29){
                android.hardware.biometrics.BiometricManager manager =
                    (android.hardware.biometrics.BiometricManager)activity.getSystemService(Context.BIOMETRIC_SERVICE);
                if(manager==null)return false;
                if(Build.VERSION.SDK_INT >= 30)
                    return manager.canAuthenticate(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
                        ==android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
                return manager.canAuthenticate()==android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS;
            }
            android.hardware.fingerprint.FingerprintManager fp=
                (android.hardware.fingerprint.FingerprintManager)activity.getSystemService(Context.FINGERPRINT_SERVICE);
            return fp!=null && fp.isHardwareDetected() && fp.hasEnrolledFingerprints();
        }catch(Exception e){return false;}
    }
    private static SharedPreferences prefs(Activity a){
        return a.getSharedPreferences(STORAGE,Context.MODE_PRIVATE);
    }
    static boolean hasBinding(Activity a){return prefs(a).contains(DATA)&&prefs(a).contains(IV);}
    static String bindingEvent(Activity a){return prefs(a).getString(LAST_EVENT,"Sin registro de activación");}
    static boolean belongsTo(Activity a,String account){return hasBinding(a)&&account!=null&&!account.isEmpty()&&account.equals(owner(a));}
    public static boolean hasSaved(Activity a) {
        try {
            String data=prefs(a).getString(DATA,""),iv=prefs(a).getString(IV,"");
            if(data.isEmpty()||iv.isEmpty()||Base64.decode(iv,Base64.NO_WRAP).length!=12||Base64.decode(data,Base64.NO_WRAP).length!=80)return false;
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);return store.containsAlias(KEY_ALIAS);
        }catch(Exception e){return false;}
    }
    static String owner(Activity a){return prefs(a).getString(OWNER,"");}
    static boolean hasSavedFor(Activity a,String account){return hasSaved(a)&&account!=null&&!account.isEmpty()&&account.equals(owner(a));}
    public static void clear(Activity a){clear(a,"Vinculación eliminada");}
    static void clear(Activity a,String reason){
        prefs(a).edit().remove(DATA).remove(IV).remove(OWNER).putString(LAST_EVENT,reason).commit();
        try{
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if(store.containsAlias(KEY_ALIAS))store.deleteEntry(KEY_ALIAS);
        }catch(Exception ignored){}
    }
    private static SecretKey key(boolean generate) throws Exception{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        SecretKey existing=(SecretKey)store.getKey(KEY_ALIAS,null);
        if(existing!=null)return existing;
        if(!generate)throw new IllegalStateException("La huella configurada cambió. Ingresá con tu contraseña.");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        KeyGenParameterSpec.Builder params=new KeyGenParameterSpec.Builder(KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true);
        if(Build.VERSION.SDK_INT>=30) {
            params.setUserAuthenticationParameters(0,KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            params.setUserAuthenticationValidityDurationSeconds(-1);
        }
        generator.init(params.build());
        return generator.generateKey();
    }
    private static BiometricPrompt prompt(Activity activity,Runnable cancelled){
        Executor executor=activity.getMainExecutor();
        BiometricPrompt.Builder builder=new BiometricPrompt.Builder(activity)
            .setTitle("Vía Traslados")
            .setSubtitle("Confirmá con tu huella para desbloquear la sesión")
            .setNegativeButton("Usar contraseña",executor,(d,w)->cancelled.run());
        if(Build.VERSION.SDK_INT>=30)builder.setAllowedAuthenticators(
            android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG);
        return builder.build();
    }
    private static String errorDetail(int code){
        if(code==BiometricPrompt.BIOMETRIC_ERROR_CANCELED||
           code==BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED)return "Autenticación cancelada. Podés volver a intentar.";
        if(code==BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT||code==BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT)
            return "Android bloqueó temporalmente la huella. Desbloqueá el teléfono o ingresá con contraseña.";
        return "No se pudo usar la huella (código Android "+code+"). Volvé a intentar o usá tu contraseña.";
    }
    private static boolean alive(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    private static Cipher encryptionCipher(Activity activity)throws Exception{
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        try{cipher.init(Cipher.ENCRYPT_MODE,key(true));}
        catch(KeyPermanentlyInvalidatedException invalidated){
            // Recreate only on explicit enrollment after password-authenticated login.
            clear(activity);cipher.init(Cipher.ENCRYPT_MODE,key(true));
        }
        return cipher;
    }
    public static void save(Activity activity,String account,String refreshToken,BooleanSupplier stillCurrent,SaveCallback callback){
        AtomicBoolean completed=new AtomicBoolean(false);
        SaveCallback finish=(ok,detail)->{if(completed.compareAndSet(false,true))callback.complete(ok,detail);};
        if(!alive(activity)||!stillCurrent.getAsBoolean()||!supported(activity)){
            finish.complete(false,"La huella no está disponible en Android. Revisá las huellas registradas y el bloqueo de pantalla.");return;
        }
        if(account==null||account.isEmpty()||refreshToken==null||!refreshToken.matches("[a-fA-F0-9]{64}")){
            finish.complete(false,"No hay una sesión válida para activar la huella. Ingresá con tu contraseña.");return;
        }
        final CancellationSignal signal=new CancellationSignal();
        try {
            final Cipher cipher=encryptionCipher(activity);
            BiometricPrompt.AuthenticationCallback auth=new BiometricPrompt.AuthenticationCallback(){
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){
                    if(completed.get()||!alive(activity))return;
                    if(!stillCurrent.getAsBoolean()){finish.complete(false,"La cuenta cambió antes de finalizar la activación.");return;}
                    try {
                        Cipher opened=result.getCryptoObject().getCipher();
                        byte[] ciphertext=opened.doFinal(refreshToken.getBytes(StandardCharsets.UTF_8));
                        String encoded=Base64.encodeToString(ciphertext,Base64.NO_WRAP);
                        String iv=Base64.encodeToString(opened.getIV(),Base64.NO_WRAP);
                        boolean stored=prefs(activity).edit().putString(DATA,encoded).putString(IV,iv).putString(OWNER,account).putString(LAST_EVENT,"Vinculación guardada").commit();
                        boolean verified=stored&&hasSavedFor(activity,account)&&encoded.equals(prefs(activity).getString(DATA,""))&&iv.equals(prefs(activity).getString(IV,""));
                        finish.complete(verified,verified?"Ingreso con huella activado.":"No se pudo verificar la sesión biométrica guardada. Intentá nuevamente.");
                    }catch(Exception e){finish.complete(false,"No se pudo proteger la sesión. Intentá nuevamente.");}
                }
                @Override public void onAuthenticationError(int code,CharSequence msg){finish.complete(false,errorDetail(code));}
            };
            prompt(activity,()->{finish.complete(false,"Activación cancelada. Podés volver a intentar.");signal.cancel();})
                .authenticate(new BiometricPrompt.CryptoObject(cipher),signal,activity.getMainExecutor(),auth);
        }catch(Exception e){finish.complete(false,"No fue posible configurar la huella. Revisá el bloqueo de pantalla e intentá nuevamente.");}
    }
    public static void unlock(Activity activity,Callback callback){
        AtomicBoolean completed=new AtomicBoolean(false);
        Callback finish=(token,error)->{if(completed.compareAndSet(false,true))callback.complete(token,error);};
        if(!alive(activity)){finish.complete(null,"La pantalla de acceso se cerró.");return;}
        if(!hasBinding(activity)){
            finish.complete(null,"No existe una vinculación biométrica guardada. Estado: "+bindingEvent(activity)+". Ingresá con contraseña y activá la huella.");return;
        }
        // Availability can fluctuate on Samsung; let the native strong CryptoObject prompt report the exact failure.
        // Never use the monitor session or a non-authenticated key as an alternative.
        final CancellationSignal signal=new CancellationSignal();
        try {
            final String blob=prefs(activity).getString(DATA,"");
            final byte[] iv=Base64.decode(prefs(activity).getString(IV,""),Base64.NO_WRAP);
            if(iv.length!=12||Base64.decode(blob,Base64.NO_WRAP).length!=80)throw new IllegalArgumentException("Invalid encrypted binding");
            final Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
            BiometricPrompt.AuthenticationCallback auth=new BiometricPrompt.AuthenticationCallback(){
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){
                    if(completed.get()||!alive(activity))return;
                    try {
                        Cipher opened=result.getCryptoObject().getCipher();
                        byte[] plain=opened.doFinal(Base64.decode(blob,Base64.NO_WRAP));
                        String secret=new String(plain,StandardCharsets.UTF_8);
                        if(!secret.matches("[a-fA-F0-9]{64}"))throw new IllegalStateException("Invalid credential");
                        finish.complete(secret,null);
                    }catch(javax.crypto.AEADBadTagException invalidated){
                        clear(activity,"Credencial cifrada dañada");
                        finish.complete(null,"La credencial biométrica se dañó. Ingresá con contraseña y volvé a activar la huella.");
                    }catch(Exception e){
                        finish.complete(null,"Android no pudo descifrar la credencial ("+e.getClass().getSimpleName()+"). La vinculación se conserva. Reintentá.");
                    }
                }
                @Override public void onAuthenticationError(int code,CharSequence message){finish.complete(null,errorDetail(code));}
            };
            prompt(activity,()->{finish.complete(null,"Autenticación cancelada. Podés volver a intentar.");signal.cancel();})
                .authenticate(new BiometricPrompt.CryptoObject(cipher),signal,activity.getMainExecutor(),auth);
        }catch(KeyPermanentlyInvalidatedException|IllegalStateException|IllegalArgumentException invalidated){
            clear(activity,"Clave biométrica invalidada o ausente");
            finish.complete(null,"La clave biométrica se invalidó o ya no existe. Ingresá con contraseña y volvé a activar la huella.");
        }catch(Exception e){
            finish.complete(null,"Android no pudo abrir el acceso biométrico ("+e.getClass().getSimpleName()+"). La vinculación se conserva. Volvé a intentar o ingresá con contraseña.");
        }
    }
}
