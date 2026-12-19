package com.rustpay.bd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Restarts the relay service after reboot or an app update. */
public class BootReceiver extends BroadcastReceiver {
    private static final String TAG = "RustPay";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? "" : String.valueOf(intent.getAction());
        Log.i(TAG, "Boot receiver: " + action);

        Context appCtx = context.getApplicationContext();
        if (!Config.isEnabled(appCtx)) return;

        RelayService.start(appCtx);
        RelayService.scheduleWatchdog(appCtx, 10 * 1000L);
        RelayJobService.schedule(appCtx);
    }
}
