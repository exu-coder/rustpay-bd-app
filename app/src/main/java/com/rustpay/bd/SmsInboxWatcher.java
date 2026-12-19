package com.rustpay.bd;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fallback SMS reader. Polls the system SMS inbox (ContentObserver + periodic
 * check from the relay service) so forwarding keeps working even when the
 * SMS_RECEIVED broadcast is not delivered to the app (some OEM ROMs block it
 * for non-default SMS apps). SmsProcessor de-duplicates with the receiver.
 */
public class SmsInboxWatcher {
    private static final String TAG = "SmsRelay";
    private static final String PREF = "rustpay_inbox_watch";
    private static final Uri INBOX = Uri.parse("content://sms/inbox");

    private static class Row {
        long id;
        String address;
        String body;
        long date;
    }

    public static void checkNow(Context ctx) {
        if (ctx == null) return;
        if (!Config.isEnabled(ctx)) return;

        try {
            SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            if (!sp.getBoolean("init", false)) {
                // First run: remember the newest existing message so old SMS
                // are not forwarded.
                long maxId = 0, maxDate = 0;
                Cursor c = null;
                try {
                    c = ctx.getContentResolver().query(INBOX, new String[]{"_id", "date"},
                            null, null, "date DESC LIMIT 1");
                    if (c != null && c.moveToFirst()) {
                        maxId = c.getLong(0);
                        maxDate = c.getLong(1);
                    }
                } finally {
                    if (c != null) try { c.close(); } catch (Exception ignored) {}
                }
                sp.edit().putBoolean("init", true)
                        .putLong("last_id", maxId)
                        .putLong("last_date", maxDate)
                        .apply();
                Log.i(TAG, "Inbox watcher initialised at id=" + maxId);
                return;
            }

            long lastId = sp.getLong("last_id", 0);
            long lastDate = sp.getLong("last_date", 0);

            List<Row> rows = new ArrayList<>();
            Cursor c = null;
            try {
                // Only ask for messages around/after the last seen one.
                c = ctx.getContentResolver().query(INBOX,
                        new String[]{"_id", "address", "body", "date"},
                        "date >= ?", new String[]{String.valueOf(Math.max(0, lastDate - 5000))},
                        "date ASC");
                if (c == null) {
                    c = ctx.getContentResolver().query(INBOX,
                            new String[]{"_id", "address", "body", "date"},
                            null, null, "date DESC LIMIT 20");
                }
                if (c != null) {
                    while (c.moveToNext()) {
                        long id = c.getLong(0);
                        if (id <= lastId) continue;
                        Row r = new Row();
                        r.id = id;
                        r.address = c.getString(1);
                        r.body = c.getString(2);
                        r.date = c.getLong(3);
                        rows.add(r);
                    }
                }
            } catch (SecurityException se) {
                // READ_SMS not granted yet
                return;
            } catch (Exception e) {
                Log.e(TAG, "Inbox query failed", e);
                return;
            } finally {
                if (c != null) try { c.close(); } catch (Exception ignored) {}
            }

            if (rows.isEmpty()) return;

            Collections.sort(rows, (a, b) -> {
                int cmp = Long.compare(a.date, b.date);
                return cmp != 0 ? cmp : Long.compare(a.id, b.id);
            });

            long newLastId = lastId;
            long newLastDate = lastDate;
            for (Row r : rows) {
                if (r.id > newLastId) newLastId = r.id;
                if (r.date > newLastDate) newLastDate = r.date;
            }
            // Persist before processing so a crash cannot replay the same SMS.
            sp.edit().putLong("last_id", newLastId).putLong("last_date", newLastDate).apply();

            for (Row r : rows) {
                Log.i(TAG, "New inbox SMS from " + r.address);
                SmsProcessor.process(ctx, r.address, r.body);
            }
        } catch (Exception e) {
            Log.e(TAG, "Inbox watcher error", e);
        }
    }

    /** Reset the cursor so the next check re-reads the inbox from the newest message. */
    public static void reset(Context ctx) {
        try {
            ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().clear().apply();
        } catch (Exception ignored) {
        }
    }
}
