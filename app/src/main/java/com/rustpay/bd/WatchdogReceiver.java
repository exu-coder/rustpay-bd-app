package com.rustpay.bd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.util.Log;

/**
 * AlarmManager watchdog. Runs every ~15 minutes and immediately after the app
 * is swiped away, to bring the relay service back and drain the retry queue.
 */
public class WatchdogReceiver extends BroadcastReceiver {
    private static final String TAG = "RustPay";
    private static final long INTERVAL_MS = 5 * 60 * 1000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context appCtx = context.getApplicationContext();
        Log.i(TAG, "Watchdog fired");

        // Always re-arm first so we keep beating even if the work below fails.
        RelayService.scheduleWatchdog(appCtx, INTERVAL_MS);
        RelayJobService.schedule(appCtx);

        if (!Config.isEnabled(appCtx)) {
            Log.i(TAG, "Watchdog: relay disabled, skipping");
            return;
        }

        RelayService.start(appCtx);

        // Also do the work inline in case the service cannot be started from
        // the background on this ROM.
        final PendingResult pending = goAsync();
        new Thread(() -> {
            PowerManager.WakeLock wl = null;
            try {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RustPay::Watchdog");
                    wl.setReferenceCounted(false);
                    wl.acquire(60 * 1000L);
                }
                SmsInboxWatcher.checkNow(appCtx);
                if (PendingQueue.size(appCtx) > 0) {
                    PendingQueue.flush(appCtx);
                }
            } catch (Exception e) {
                Log.e(TAG, "Watchdog work failed", e);
            } finally {
                try {
                    if (wl != null && wl.isHeld()) wl.release();
                } catch (Exception ignored) {
                }
                try {
                    pending.finish();
                } catch (Exception ignored) {
                }
            }
        }).start();
    }
}
