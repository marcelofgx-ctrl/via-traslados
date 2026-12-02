package uy.viatraslados.conductor;
import android.content.Context;
import android.media.*;
import android.os.*;

/** Original two-note chime; never plays on an unconfirmed gesture. */
final class TripConfirmation {
 private static final java.util.concurrent.ExecutorService audio=java.util.concurrent.Executors.newSingleThreadExecutor();
 private static final short[] PCM=makeChime();
 private static short[] makeChime(){
  int rate=24000;short[] s=new short[rate*320/1000];
  double[] freqs={659.255,987.767};int[] offsets={0,rate*105/1000};
  for(int n=0;n<s.length;n++){
   double sample=0;
   for(int k=0;k<2;k++){
    double t=(n-offsets[k])/(double)rate;
    if(t<0||t>=.215)continue;
    double envelope=Math.min(1,t/.009)*Math.exp(-t*16)*Math.min(1,(.215-t)/.026);
    sample+=envelope*(Math.sin(2*Math.PI*freqs[k]*t)+.16*Math.sin(4*Math.PI*freqs[k]*t));
   }
   s[n]=(short)Math.round(Math.max(-1,Math.min(1,sample*.34))*32767);
  }
  return s;
 }
 static void play(Context context){
  Context c=context.getApplicationContext();
  try{
   Vibrator v=Build.VERSION.SDK_INT>=31?((VibratorManager)c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)).getDefaultVibrator():(Vibrator)c.getSystemService(Context.VIBRATOR_SERVICE);
   if(v!=null&&v.hasVibrator())v.vibrate(VibrationEffect.createOneShot(220,VibrationEffect.DEFAULT_AMPLITUDE),new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build());
  }catch(Exception ignored){}
  audio.execute(()->{
   AudioTrack track=null;
   try{
    track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).setAudioFormat(new AudioFormat.Builder().setSampleRate(24000).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(PCM.length*2).build();
    if(track.write(PCM,0,PCM.length)!=PCM.length)return;
    track.setVolume(.65f);track.play();Thread.sleep(380);
   }catch(Exception ignored){}finally{if(track!=null){try{track.release();}catch(Exception ignored){}}}
  });
 }
 private TripConfirmation(){}
}
