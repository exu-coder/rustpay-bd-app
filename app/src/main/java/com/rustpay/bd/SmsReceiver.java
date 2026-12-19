package com.rustpay.bd;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

import java.util.Map;

public class SmsReceiver extends BroadcastReceiver {
    private static final String TAG = "SmsRelay";
    private static final String SMS_RECEIVED = "android.provider.Telephony.SMS_RECEIVED";
    private static final String PREF = "rustpay_dedupe";
    private static final long DEDUPE_WINDOW_MS = 5 * 60 * 1000L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !SMS_RECEIVED.equals(intent.getAction())) return;

        if (!Config.isEnabled(context)) {
            Log.i(TAG, "Relay disabled, ignoring SMS");
            return;
        }

        // Keep the relay service alive so this process is not frozen/killed
        // between SMS messages.
        RelayService.start(context);

        final PendingResult pending = goAsync();
        final Context appCtx = context.getApplicationContext();

        new Thread(() -> {
            try {
                handleSms(appCtx, intent);
            } catch (Exception e) {
                Log.e(TAG, "Error handling SMS", e);
                LogStore.append(appCtx, "❌ ERROR", "Failed to process SMS", e.getClass().getSimpleName() + ": " + e.getMessage());
            } finally {
                try {
                    pending.finish();
                } catch (Exception ignored) {
                }
            }
        }).start();
    }

    private void handleSms(Context ctx, Intent intent) {
        Bundle bundle = intent.getExtras();
        if (bundle == null) return;

        Object[] pdus = (Object[]) bundle.get("pdus");
        String format = bundle.getString("format");
        if (pdus == null || pdus.length == 0) return;

        // Concatenate message parts from same sender
        String sender = null;
        StringBuilder body = new StringBuilder();

        for (Object pdu : pdus) {
            SmsMessage msg;
            if (format != null) {
                msg = SmsMessage.createFromPdu((byte[]) pdu, format);
            } else {
                msg = SmsMessage.createFromPdu((byte[]) pdu);
            }
            if (msg == null) continue;
            if (sender == null) sender = msg.getDisplayOriginatingAddress();
            if (msg.getMessageBody() != null) body.append(msg.getMessageBody());
        }

        String from = sender != null ? sender : "unknown";
        String text = body.toString();
        if (text.trim().isEmpty()) return;

        SmsParser.Result parsed = SmsParser.parse(from, text);

        String summary = parsed.provider
                + " | TrxID: " + (parsed.trxId != null ? parsed.trxId : "N/A")
                + " | Amount: " + (parsed.amount != null ? parsed.amount : "N/A");

        String dedupeKey = from + "|" + (parsed.trxId != null ? parsed.trxId : Integer.toHexString(text.hashCode()))
                + "|" + (parsed.amount != null ? parsed.amount : "");
        if (isDuplicate(ctx, dedupeKey)) {
            Log.i(TAG, "Duplicate SMS ignored: " + summary);
            LogStore.append(ctx, "⏭ DUPLICATE", summary, "Same transaction already forwarded");
            return;
        }
        markSent(ctx, dedupeKey);

        String tgMessage = SmsParser.formatTelegramMessage(parsed);
        TelegramSender.SendResult result = TelegramSender.send(
                Config.getBotToken(ctx),
                Config.getChatId(ctx),
                tgMessage
        );

        if (result.ok) {
            Log.i(TAG, "Sent to Telegram: " + summary);
            LogStore.append(ctx, "✅ SENT", summary, "From: " + from);
        } else {
            Log.e(TAG, "Telegram send failed: " + result.error);
            // Keep the message and retry from the service/watchdog when the
            // network comes back.
            PendingQueue.add(ctx, tgMessage, summary);
            LogStore.append(ctx, "⏳ QUEUED", summary, "From: " + from + "\nWill retry automatically.\nError: " + result.error);
        }
    }

    private boolean isDuplicate(Context ctx, String key) {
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

    private void markSent(Context ctx, String key) {
        try {
            SharedPreferences p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            p.edit().putLong(key, System.currentTimeMillis()).apply();
        } catch (Exception ignored) {
        }
    }

    private void prune(SharedPreferences p, long now) {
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
