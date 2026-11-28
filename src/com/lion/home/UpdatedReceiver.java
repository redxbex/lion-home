package com.lion.home;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** After Lion Home updates itself, open it again (it is the home screen). */
public class UpdatedReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) return;
        // through HOME, not by class name: a plain start puts it in a normal task and the next HOME press makes a second copy
        try { c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(c.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); } catch (Exception ignored) {}
    }
}
