package com.rustpay.bd;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the Rust Pay relay alive in the background.
 *
 * The SMS receiver already wakes the app when an SMS arrives, but without a
 * foreground service Android (and especially Xiaomi/Oppo/Vivo/Realme ROMs) will
 * freeze or kill the process after a while, which is why forwarding used to
 * stop working after some time. This service:
 *   - runs as a foreground service with an ongoing notification
 *   - holds a short, renewed wake lock so retries complete while dozing
 *   - retries failed Telegram sends from the persistent queue
 *   - re-arms an AlarmManager watchdog so it comes back if it is killed
 */
public class RelayService extends Service {
    private static final String TAG = "RustPay";
    private static final String CHANNEL_ID = "rustpay_relay";
    private static final int NOTIFICATION_ID = 1001;

    public static final String ACTION_START = "com.rustpay.bd.START_RELAY";
    public static final String ACTION_STOP = "com.rustpay.bd.STOP_RELAY";

    private static final long HEARTBEAT_MS = 30 * 1000L;
    private static final long WAKE_LOCK_MS = 60 * 1000L;
    private static final long WATCHDOG_MS = 5 * 60 * 1000L;

    private static volatile boolean running = false;

    private static final long INBOX_POLL_MS = 3000L;

    private Handler handler;
    private ExecutorService worker;
    private ContentObserver inboxObserver;
    private PowerManager.WakeLock wakeLock;
    private long startedAt = 0;
    private long ticks = 0;

    public static boolean isRunning() {
        return running;
    }

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, RelayService.class);
        i.setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Exception e) {
            Log.e(TAG, "Could not start relay service", e);
        }
    }

    public static void stop(Context ctx) {
        Intent i = new Intent(ctx, RelayService.class);
        i.setAction(ACTION_STOP);
        try {
            ctx.startService(i);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
        worker = Executors.newSingleThreadExecutor();
        running = true;
        createChannel();
        startInboxWatcher();
        startedAt = System.currentTimeMillis();
        RelayJobService.schedule(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            running = false;
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        startInForeground();
        scheduleWatchdog(this, WATCHDOG_MS);
        RelayJobService.schedule(this);

        handler.removeCallbacks(tick);
        handler.post(tick);
        handler.removeCallbacks(inboxPoll);
        handler.postDelayed(inboxPoll, 800);

        // Pick up any SMS that arrived while the service was down.
        worker.execute(() -> SmsInboxWatcher.checkNow(getApplicationContext()));
        return START_STICKY;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            try {
                ticks++;
                // Hold the CPU awake only while there is queued work; SMS
                // delivery and exact alarms wake the CPU on their own.
                if (Config.isEnabled(RelayService.this) && PendingQueue.size(RelayService.this) > 0) {
                    acquireWakeLock();
                    // network work must not run on the main thread
                    new Thread(() -> {
                        try {
                            PendingQueue.flush(getApplicationContext());
                            updateNotification();
                        } catch (Exception e) {
                            Log.e(TAG, "Queue flush failed", e);
                        }
                    }).start();
                }
                updateNotification();
            } catch (Exception e) {
                Log.e(TAG, "Heartbeat error", e);
            }
            handler.postDelayed(this, HEARTBEAT_MS);
        }
    };

    private final Runnable inboxPoll = new Runnable() {
        @Override
        public void run() {
            if (worker != null && !worker.isShutdown()) {
                worker.execute(() -> {
                    try {
                        SmsInboxWatcher.checkNow(getApplicationContext());
                    } catch (Exception e) {
                        Log.e(TAG, "Inbox poll failed", e);
                    }
                });
            }
            handler.postDelayed(this, INBOX_POLL_MS);
        }
    };

    private void startInboxWatcher() {
        try {
            inboxObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange) {
                    onChange(selfChange, null);
                }

                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    if (worker != null && !worker.isShutdown()) {
                        worker.execute(() -> {
                            try {
                                SmsInboxWatcher.checkNow(getApplicationContext());
                            } catch (Exception e) {
                                Log.e(TAG, "Inbox observer failed", e);
                            }
                        });
                    }
                }
            };
            getContentResolver().registerContentObserver(Uri.parse("content://sms/inbox"), true, inboxObserver);
        } catch (Exception e) {
            Log.e(TAG, "Could not register inbox observer", e);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // User swiped the app away: come straight back.
        Log.i(TAG, "Task removed, scheduling restart");
        scheduleWatchdog(this, 5 * 1000L);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        Log.w(TAG, "Relay service destroyed, scheduling restart");
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
            handler.removeCallbacks(inboxPoll);
        }
        if (inboxObserver != null) {
            try {
                getContentResolver().unregisterContentObserver(inboxObserver);
            } catch (Exception ignored) {
            }
            inboxObserver = null;
        }
        if (worker != null) {
            worker.shutdownNow();
            worker = null;
        }
        releaseWakeLock();
        running = false;
        // Try to come back unless the user switched the relay off.
        if (Config.isEnabled(this)) {
            scheduleWatchdog(this, 10 * 1000L);
        }
        super.onDestroy();
    }

    @Override
    public void onTimeout(int startId, int fgsType) {
        Log.w(TAG, "Foreground service timeout (" + fgsType + "), restarting");
        stopSelf();
        scheduleWatchdog(this, 5000L);
    }

    @Override
    public void onTimeout(int startId) {
        Log.w(TAG, "Foreground service timeout, restarting");
        stopSelf();
        scheduleWatchdog(this, 5000L);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startInForeground() {
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                // specialUse has no 6-hour/24h timeout like dataSync on Android 15
                startForeground(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            Log.e(TAG, "startForeground failed", e);
            try {
                startForeground(NOTIFICATION_ID, n);
            } catch (Exception ignored) {
            }
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Rust Pay relay", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Keeps SMS forwarding to Telegram running");
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification() {
        int icon = getResources().getIdentifier("ic_launcher", "mipmap", getPackageName());
        if (icon == 0) icon = android.R.drawable.stat_notify_sync;

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);

        int pending = PendingQueue.size(this);
        boolean enabled = Config.isEnabled(this);
        String text = enabled
                ? "Listening for payment SMS • " + (pending > 0 ? pending + " queued" : "all sent")
                : "Relay is switched off";

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(Notification.PRIORITY_LOW);
        }
        b.setContentTitle("Rust Pay relay " + (enabled ? "active" : "paused"))
                .setContentText(text)
                .setSmallIcon(icon)
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            b.setVisibility(Notification.VISIBILITY_PUBLIC);
        }
        return b.build();
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (Exception ignored) {
        }
    }

    private void acquireWakeLock() {
        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                if (pm == null) return;
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RustPay::RelayWakeLock");
                wakeLock.setReferenceCounted(false);
            }
            if (!wakeLock.isHeld()) {
                wakeLock.acquire(WAKE_LOCK_MS);
            }
        } catch (Exception e) {
            Log.e(TAG, "WakeLock error", e);
        }
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {
        }
        wakeLock = null;
    }

    /** Arm the alarm that brings the service back if it is killed. */
    public static void scheduleWatchdog(Context ctx, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(ctx, WatchdogReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, 4242, i, flags);
            long at = SystemClock.elapsedRealtime() + delayMs;
            boolean exact = true;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    exact = am.canScheduleExactAlarms();
                } catch (Exception ignored) {
                    exact = false;
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (exact) {
                    try {
                        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
                        return;
                    } catch (SecurityException ignored) {
                    }
                }
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
            }
        } catch (Exception e) {
            Log.e(TAG, "Watchdog schedule failed", e);
        }
    }

    public long getStartedAt() {
        return startedAt;
    }

    public long getTicks() {
        return ticks;
    }
}
