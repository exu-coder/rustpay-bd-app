package com.smsrelay.payment;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class LogStore {
    private static final String PREF = "sms_relay_log";
    private static final String KEY = "entries";
    public static final String ACTION_LOG_UPDATED = "com.smsrelay.payment.LOG_UPDATED";
    private static final int MAX_ENTRIES = 100;

    public static void append(Context ctx, String status, String summary, String detail) {
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONArray arr = loadArray(prefs);
            JSONObject obj = new JSONObject();
            obj.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date()));
            obj.put("status", status);
            obj.put("summary", summary);
            obj.put("detail", detail);
            // prepend
            JSONArray out = new JSONArray();
            out.put(obj);
            for (int i = 0; i < arr.length() && i < MAX_ENTRIES - 1; i++) {
                out.put(arr.get(i));
            }
            prefs.edit().putString(KEY, out.toString()).apply();
        } catch (Exception ignored) {
        }

        try {
            Intent i = new Intent(ACTION_LOG_UPDATED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Exception ignored) {
        }
    }

    public static String getAllText(Context ctx) {
        try {
            SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
            JSONArray arr = loadArray(prefs);
            if (arr.length() == 0) return "No SMS processed yet.\n\nWhen a payment SMS arrives, it will be parsed and sent to your Telegram bot.";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                sb.append("[").append(o.optString("time")).append("] ");
                sb.append(o.optString("status")).append("\n");
                sb.append(o.optString("summary")).append("\n");
                String detail = o.optString("detail", "");
                if (!detail.isEmpty()) {
                    sb.append(detail).append("\n");
                }
                sb.append("\n");
            }
            return sb.toString().trim();
        } catch (Exception e) {
            return "Could not load log.";
        }
    }

    public static void clear(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY, "[]").apply();
        try {
            Intent i = new Intent(ACTION_LOG_UPDATED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (Exception ignored) {
        }
    }

    private static JSONArray loadArray(SharedPreferences prefs) {
        try {
            String raw = prefs.getString(KEY, "[]");
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }
}
