package uy.viatraslados.conductor;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64InputStream;
import android.util.Base64;
/** Approved high-resolution decorative crops; no private or operational data. */
final class AuthArt {
 private static Bitmap hero,car;
 static synchronized Bitmap hero(Context c){if(hero==null)hero=decode(c,"auth_hero.b64");return hero;}
 static synchronized Bitmap car(Context c){if(car==null)car=decode(c,"auth_car.b64");return car;}
 private static Bitmap decode(Context c,String name){
  try(java.io.InputStream in=c.getAssets().open(name);Base64InputStream b64=new Base64InputStream(in,Base64.DEFAULT)){return BitmapFactory.decodeStream(b64);}
  catch(java.io.IOException|IllegalArgumentException e){return null;}
 }
}
