package com.smsrelay.payment;

import android.content.Context;
import android.content.SharedPreferences;

public class Config {
    private static final String PREF = "sms_relay_config";

    // Defaults provided by user
    public static final String DEFAULT_BOT_TOKEN = "9204698147:AAHYWwxgrez9wTCY75_wzT29cdyniSiAgzw";
    public static final String DEFAULT_CHAT_ID = "8379062893";
    public static final String DEFAULT_CHANNEL_URL = "https://t.me/+azU_8tk-ogJlYjJl";

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static String getBotToken(Context ctx) {
        return prefs(ctx).getString("bot_token", DEFAULT_BOT_TOKEN);
    }

    public static void setBotToken(Context ctx, String v) {
        prefs(ctx).edit().putString("bot_token", v.trim()).apply();
    }

    public static String getChatId(Context ctx) {
        return prefs(ctx).getString("chat_id", DEFAULT_CHAT_ID);
    }

    public static void setChatId(Context ctx, String v) {
        prefs(ctx).edit().putString("chat_id", v.trim()).apply();
    }

    public static String getChannelUrl(Context ctx) {
        return prefs(ctx).getString("channel_url", DEFAULT_CHANNEL_URL);
    }

    public static void setChannelUrl(Context ctx, String v) {
        prefs(ctx).edit().putString("channel_url", v.trim()).apply();
    }

    public static boolean isEnabled(Context ctx) {
        return prefs(ctx).getBoolean("enabled", true);
    }

    public static void setEnabled(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean("enabled", v).apply();
    }
}
