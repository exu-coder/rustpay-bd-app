package com.smsrelay.payment;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.telephony.SmsMessage;
import android.util.Log;

public class SmsReceiver extends BroadcastReceiver {
    private static final String TAG = "SmsRelay";
    private static final String SMS_RECEIVED = "android.provider.Telephony.SMS_RECEIVED";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !SMS_RECEIVED.equals(intent.getAction())) return;

        if (!Config.isEnabled(context)) {
            Log.i(TAG, "Relay disabled, ignoring SMS");
            return;
        }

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
            LogStore.append(ctx, "❌ FAILED", summary, "From: " + from + "\nError: " + result.error);
        }
    }
}
