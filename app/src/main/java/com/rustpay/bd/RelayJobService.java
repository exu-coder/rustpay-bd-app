package com.rustpay.bd;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;
import android.util.Log;

/**
 * Periodic JobScheduler backup. Jobs survive process death and reboots on
 * Android, so even if the foreground service is killed or an OEM ROM clears
 * alarms, this wakes the app every ~15 minutes to read the SMS inbox and send
 * anything that was missed.
 */
public class RelayJobService extends JobService {
    private static final String TAG = "RustPay";
    private static final int JOB_ID = 0x5255; // 'RU'
    private static final long INTERVAL_MS = 15 * 60 * 1000L;

    public static void schedule(Context ctx) {
        try {
            JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null) return;
            JobInfo existing = null;
            try {
                existing = js.getPendingJob(JOB_ID);
            } catch (Exception ignored) {
            }
            if (existing != null) return;

            JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, RelayJobService.class))
                    .setPeriodic(INTERVAL_MS)
                    .setPersisted(true)
                    .setImportantWhileForeground(false)
                    .build();
            js.schedule(job);
        } catch (Exception e) {
            Log.e(TAG, "Job schedule failed", e);
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        final Context appCtx = getApplicationContext();
        Log.i(TAG, "Relay job started");
        if (Config.isEnabled(appCtx)) {
            RelayService.start(appCtx);
            scheduleWatchdog(appCtx, 5 * 1000L);
        }
        new Thread(() -> {
            PowerManager.WakeLock wl = null;
            try {
                PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RustPay::RelayJob");
                    wl.setReferenceCounted(false);
                    wl.acquire(60 * 1000L);
                }
                if (Config.isEnabled(appCtx)) {
                    SmsInboxWatcher.checkNow(appCtx);
                    if (PendingQueue.size(appCtx) > 0) PendingQueue.flush(appCtx);
                }
            } catch (Exception e) {
                Log.e(TAG, "Relay job work failed", e);
            } finally {
                try {
                    if (wl != null && wl.isHeld()) wl.release();
                } catch (Exception ignored) {
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return Config.isEnabled(getApplicationContext());
    }

    private static void scheduleWatchdog(Context ctx, long delayMs) {
        try {
            RelayService.scheduleWatchdog(ctx, delayMs);
        } catch (Throwable ignored) {
        }
    }
}
