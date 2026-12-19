package com.rustpay.bd;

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

        Log.i(TAG, "SMS_RECEIVED broadcast received");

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
        SmsProcessor.process(ctx, from, body.toString());
    }
}
