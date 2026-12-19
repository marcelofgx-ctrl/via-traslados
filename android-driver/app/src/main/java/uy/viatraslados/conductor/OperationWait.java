package uy.viatraslados.conductor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Reusable, non-dismissable only while an operational request is actually pending. */
final class OperationWait {
    private final AlertDialog dialog;
    final ProgressBar spinner;
    final TextView status;

    OperationWait(Activity activity,String phase){
        int dp=Math.max(1,Math.round(activity.getResources().getDisplayMetrics().density));
        LinearLayout layout=new LinearLayout(activity);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setPadding(24*dp,18*dp,24*dp,20*dp);
        spinner=new ProgressBar(activity);
        spinner.setIndeterminate(true);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(0xff087d6a));
        spinner.setContentDescription("Operación en curso");
        spinner.setTag("operation-wait-spinner");
        layout.addView(spinner,new LinearLayout.LayoutParams(32*dp,32*dp));
        status=new TextView(activity);
        status.setTextColor(0xff183134);
        status.setTextSize(15);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setTag("operation-wait-status");
        LinearLayout.LayoutParams words=new LinearLayout.LayoutParams(0,-2,1);
        words.leftMargin=16*dp;
        layout.addView(status,words);
        status.setText(phase);
        dialog=new AlertDialog.Builder(activity).setTitle("Un momento…").setView(layout)
            .setCancelable(false).create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
    }
    void phase(String value){if(dialog.isShowing())status.setText(value);}
    void close(){if(dialog.isShowing())dialog.dismiss();}
    boolean isShowing(){return dialog.isShowing();}
}
