package uy.viatraslados.conductor;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import okhttp3.*;
import org.json.JSONObject;

/** Active-session credential, separate from the optional biometric login vault. */
final class StaffSession {
    private static final String ALIAS="via_active_staff_session_v1", PREF="via_active_staff_session_v1";
    private static final Object NETWORK=new Object();
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS)
        .readTimeout(15,TimeUnit.SECONDS).callTimeout(20,TimeUnit.SECONDS).build();
    private static Result cached;
    private static volatile long updateEpoch;
    static long updateEpoch(){return updateEpoch;}
    private static String cachedRefresh="";
    static final class Saved {
        final String actor,refresh;
        final boolean resumeUi;
        Saved(String a,String r,boolean ui){actor=a;refresh=r;resumeUi=ui;}
    }
    static final class Result {
        final int status;final String token,refresh;final JSONObject user;
        Result(int s,String t,String r,JSONObject u){status=s;token=t;refresh=r;user=u;}
        boolean ok(){return status==200&&user!=null&&!token.isEmpty();}
        boolean denied(){return status==401||status==403;}
    }
    private static Result failure(int status){return new Result(status,"","",null);}
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    private static SecretKey key(boolean create)throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        SecretKey k=(SecretKey)ks.getKey(ALIAS,null);
        if(k!=null)return k;
        if(!create)throw new IllegalStateException("No session key");
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return g.generateKey();
    }
    static synchronized Saved read(Context c){
        try{
            String data=prefs(c).getString("data",null),iv=prefs(c).getString("iv",null);
            if(data==null||iv==null)return null;
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)));
            JSONObject j=new JSONObject(new String(cipher.doFinal(Base64.decode(data,Base64.NO_WRAP)),StandardCharsets.UTF_8));
            String a=j.getString("actor"),r=j.getString("refresh");
            return !a.isEmpty()&&r.matches("[a-fA-F0-9]{64}")?new Saved(a,r,j.optBoolean("resumeUi",false)):null;
        }catch(Exception e){return null;}
    }
    // A monitor credential alone never grants foreground access. Legacy entries default to locked.
    static synchronized Saved foreground(Context c){
        Saved saved=read(c);
        return saved!=null&&saved.resumeUi?saved:null;
    }
    static synchronized void lockUi(Context c){
        Saved s=read(c);
        if(s==null||!store(c,s.actor,s.refresh,false))clear(c);
    }
    static synchronized boolean save(Context c,String actor,String refresh){
        return store(c,actor,refresh,false);
    }
    static synchronized boolean rememberLogin(Context c,String actor,String refresh){
        boolean saved=store(c,actor,refresh,true);
        if(!saved)clear(c);
        return saved;
    }
    private static boolean store(Context c,String actor,String refresh,boolean ui){
        if(actor==null||actor.isEmpty()||refresh==null||!refresh.matches("[a-fA-F0-9]{64}"))return false;
        Saved prev=read(c);
        if(prev!=null&&actor.equals(prev.actor)&&refresh.equals(prev.refresh)&&ui==prev.resumeUi)return true;
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
            byte[] data=cipher.doFinal(new JSONObject().put("actor",actor).put("refresh",refresh).put("resumeUi",ui).toString().getBytes(StandardCharsets.UTF_8));
            boolean ok=prefs(c).edit().putString("data",Base64.encodeToString(data,Base64.NO_WRAP))
                .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)).commit();
            if(ok&&prev!=null&&!actor.equals(prev.actor)){updateEpoch++;UpdateCheckJob.cancelNotice(c);}
            cached=null;cachedRefresh="";return ok;
        }catch(Exception e){return false;}
    }
    static synchronized void clear(Context c){
        updateEpoch++;UpdateCheckJob.cancel(c);
        cached=null;cachedRefresh="";
        prefs(c).edit().clear().commit();
        try{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);ks.deleteEntry(ALIAS);}catch(Exception ignored){}
    }
    private static boolean same(Saved a,Saved b){return a!=null&&b!=null&&a.actor.equals(b.actor)&&a.refresh.equals(b.refresh)&&a.resumeUi==b.resumeUi;}
    static Result renew(Context c,Saved expected,String stale){
        return renew(c,expected,stale,false);
    }
    static Result renewForeground(Context c,Saved expected,String stale){
        return renew(c,expected,stale,true);
    }
    private static Result renew(Context c,Saved expected,String stale,boolean foreground){
        if(expected==null)return failure(401);
        synchronized(NETWORK){
            synchronized(StaffSession.class){
                if(!same(expected,read(c)))return failure(409);
                if(!foreground&&cached!=null&&cached.ok()&&cachedRefresh.equals(expected.refresh)&&!cached.token.equals(stale)&&stale!=null)return cached;
            }
            try{
                RequestBody body=RequestBody.create(new JSONObject().put("refreshToken",expected.refresh).put("keepSession",foreground&&expected.resumeUi).toString(),MediaType.get("application/json; charset=utf-8"));
                Request req=new Request.Builder().url("https://via-traslados-api.marcelof-gx.workers.dev/api/staff/refresh")
                    .header("Accept","application/json").header("Cache-Control","no-cache").post(body).build();
                try(Response r=CLIENT.newCall(req).execute()){
                    if(!r.isSuccessful()){
                        // Do not erase credentials on HTML edge challenges or network failures.
                        if(r.code()==401||r.code()==403){
                            if(r.body()==null||r.body().contentLength()>8192)return failure(0);
                            JSONObject error=new JSONObject(r.body().string());
                            if(error.optString("error","").trim().isEmpty())return failure(0);
                        }
                        synchronized(StaffSession.class){
                            if(!same(expected,read(c)))return failure(409);
                            if(r.code()==401||r.code()==403)clear(c);
                        }
                        return failure(r.code());
                    }
                    if(r.body()==null)return failure(0);
                    JSONObject json=new JSONObject(r.body().string()),user=json.getJSONObject("user");
                    String token=json.getString("token"),refresh=json.optString("refreshToken",expected.refresh);
                    if(!expected.actor.equals(user.optString("id"))||!RequestMonitorService.validBearer(token)||!refresh.matches("[a-fA-F0-9]{64}"))return failure(0);
                    synchronized(StaffSession.class){
                        if(!same(expected,read(c)))return failure(409);
                        if(!store(c,expected.actor,refresh,expected.resumeUi))return failure(0);
                        cached=new Result(200,token,refresh,user);cachedRefresh=refresh;return cached;
                    }
                }
            }catch(Exception e){return failure(0);}
        }
    }
}
