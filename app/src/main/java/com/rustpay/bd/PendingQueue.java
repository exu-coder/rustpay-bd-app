package com.rustpay.bd;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Persistent retry queue for Telegram messages that could not be delivered
 * (no network, doze, Telegram error). The relay service drains it whenever
 * the device is online again.
 */
public class PendingQueue {
    private static final String TAG = "RustPay";
    private static final String PREF = "rustpay_pending";
    private static final String KEY = "items";
    private static final int MAX_ITEMS = 60;

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static synchronized void add(Context ctx, String text, String summary) {
        if (text == null || text.trim().isEmpty()) return;
        try {
            JSONArray arr = load(prefs(ctx));
            JSONObject o = new JSONObject();
            o.put("id", System.currentTimeMillis() + "-" + Math.random());
            o.put("text", text);
            o.put("summary", summary == null ? "" : summary);
            o.put("ts", System.currentTimeMillis());
            o.put("attempts", 0);

            JSONArray out = new JSONArray();
            out.put(o);
            for (int i = 0; i < arr.length() && i < MAX_ITEMS - 1; i++) out.put(arr.get(i));
            save(prefs(ctx), out);
            Log.i(TAG, "Queued message for retry, size=" + out.length());
        } catch (Exception e) {
            Log.e(TAG, "Queue add failed", e);
        }
    }

    public static synchronized int size(Context ctx) {
        return load(prefs(ctx)).length();
    }

    /** Try to deliver everything in the queue. Returns number delivered. */
    public static synchronized int flush(Context ctx) {
        SharedPreferences p = prefs(ctx);
        JSONArray arr = load(p);
        if (arr.length() == 0) return 0;

        String token = Config.getBotToken(ctx);
        String chatId = Config.getChatId(ctx);
        JSONArray remaining = new JSONArray();
        int delivered = 0;

        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String text = o.optString("text", "");
            if (text.isEmpty()) continue;

            TelegramSender.SendResult r = TelegramSender.send(token, chatId, text);
            if (r.ok) {
                delivered++;
                LogStore.append(ctx, "✅ SENT (retry)", o.optString("summary", "Queued SMS"), "Delivered after reconnect");
            } else {
                try {
                    o.put("attempts", o.optInt("attempts", 0) + 1);
                } catch (Exception ignored) {
                }
                remaining.put(o);
            }
        }

        save(p, remaining);
        Log.i(TAG, "Retried queue: delivered=" + delivered + " left=" + remaining.length());
        return delivered;
    }

    public static synchronized void clear(Context ctx) {
        save(prefs(ctx), new JSONArray());
    }

    private static JSONArray load(SharedPreferences p) {
        try {
            return new JSONArray(p.getString(KEY, "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static void save(SharedPreferences p, JSONArray arr) {
        p.edit().putString(KEY, arr.toString()).apply();
    }
}
