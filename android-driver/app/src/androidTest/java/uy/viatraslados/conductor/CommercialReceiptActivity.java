package uy.viatraslados.conductor;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import java.io.InputStream;
import java.security.MessageDigest;

/** In the separate instrumentation APK, with its own UID. No network or phone data. */
public final class CommercialReceiptActivity extends Activity {
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        Intent envelope=getIntent();
        Button done=new Button(this);
        try{
            Intent data=Intent.ACTION_CHOOSER.equals(envelope.getAction())?
                envelope.getParcelableExtra(Intent.EXTRA_INTENT):envelope;
            if(Intent.ACTION_SEND.equals(data.getAction())){
                Uri uri=data.getParcelableExtra(Intent.EXTRA_STREAM);
                int pid=android.os.Process.myPid(),uid=android.os.Process.myUid();
                if(!getPackageName().endsWith(".test")||!uri.getAuthority().equals("uy.viatraslados.conductor.autoprecalcqa.profilephotos")
                    ||!uri.getPath().startsWith("/commercial_share/")||!uri.equals(envelope.getClipData().getItemAt(0).getUri())
                    ||checkUriPermission(uri,pid,uid,Intent.FLAG_GRANT_READ_URI_PERMISSION)!=PackageManager.PERMISSION_GRANTED
                    ||checkUriPermission(uri,pid,uid,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==PackageManager.PERMISSION_GRANTED)
                    throw new SecurityException("Wrong URI grant");
                MessageDigest sha=MessageDigest.getInstance("SHA-256");
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)sha.update(buf,0,n);
                }
                done.setText("READ "+android.util.Base64.encodeToString(sha.digest(),android.util.Base64.NO_WRAP));
            }else done.setText("CANCEL");
        }catch(Exception failure){done.setText("FAIL "+failure.getClass().getSimpleName());}
        done.setAllCaps(false);
        done.setContentDescription("QA receipt");
        done.setOnClickListener(v->{setResult(RESULT_CANCELED);finish();});
        setContentView(done);
    }
}
