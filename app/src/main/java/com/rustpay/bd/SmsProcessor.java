package com.rustpay.bd;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.Map;

/**
 * Shared SMS processing pipeline used by both the SMS_RECEIVED broadcast
 * receiver and the inbox watcher (fallback for ROMs that do not deliver the
 * broadcast to non-default SMS apps).
 */
public class SmsProcessor {
    private static final String TAG = "SmsRelay";
    private static final String PREF = "rustpay_dedupe";
    private static final long DEDUPE_WINDOW_MS = 10 * 60 * 1000L;
    private static final Object LOCK = new Object();

    public static void process(Context ctx, String from, String body) {
        if (ctx == null) return;
        if (body == null || body.trim().isEmpty()) return;
        if (!Config.isEnabled(ctx)) return;

        synchronized (LOCK) {
            String sender = from == null ? "unknown" : from;
            SmsParser.Result parsed = SmsParser.parse(sender, body);

            String summary = parsed.provider
                    + " | TrxID: " + (parsed.trxId != null ? parsed.trxId : "N/A")
                    + " | Amount: " + (parsed.amount != null ? parsed.amount : "N/A");

            String dedupeKey = sender + "|" + (parsed.trxId != null ? parsed.trxId : Integer.toHexString(body.hashCode()))
                    + "|" + (parsed.amount != null ? parsed.amount : "");
            if (isDuplicate(ctx, dedupeKey)) {
                Log.i(TAG, "Duplicate SMS ignored: " + summary);
                return;
            }
            markSeen(ctx, dedupeKey);

            String tgMessage = SmsParser.formatTelegramMessage(parsed);
            TelegramSender.SendResult result = TelegramSender.send(
                    Config.getBotToken(ctx),
                    Config.getChatId(ctx),
                    tgMessage
            );

            if (result.ok) {
                Log.i(TAG, "Sent to Telegram: " + summary);
                LogStore.append(ctx, "✅ SENT", summary, "From: " + sender);
            } else {
                Log.e(TAG, "Telegram send failed: " + result.error);
                PendingQueue.add(ctx, tgMessage, summary);
                LogStore.append(ctx, "⏳ QUEUED", summary, "From: " + sender
                        + "\nWill retry automatically.\nError: " + result.error);
            }
        }
    }

    private static boolean isDuplicate(Context ctx, String key) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            long now = System.currentTimeMillis();
            long seen = p.getLong(key, 0L);
            prune(p, now);
            return seen > 0 && (now - seen) < DEDUPE_WINDOW_MS;
        } catch (Exception e) {
            return false;
        }
    }

    private static void markSeen(Context ctx, String key) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            p.edit().putLong(key, System.currentTimeMillis()).apply();
        } catch (Exception ignored) {
        }
    }

    private static void prune(SharedPreferences p, long now) {
        try {
            Map<String, ?> all = p.getAll();
            if (all.size() < 40) return;
            SharedPreferences.Editor ed = p.edit();
            for (Map.Entry<String, ?> e : all.entrySet()) {
                Object v = e.getValue();
                if (v instanceof Long && (now - (Long) v) > DEDUPE_WINDOW_MS) {
                    ed.remove(e.getKey());
                }
            }
            ed.apply();
        } catch (Exception ignored) {
        }
    }
}
