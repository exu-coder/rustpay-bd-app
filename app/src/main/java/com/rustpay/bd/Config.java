package com.rustpay.bd;

import android.content.Context;
import android.content.SharedPreferences;

public class Config {
    private static final String PREF = "rustpay_config";

    // Defaults provided by user
    public static final String DEFAULT_BOT_TOKEN = "9204698147:AAHYWwxgrez9wTCY75_wzT29cdyniSiAgzw";
    public static final String DEFAULT_CHAT_ID = "-1005738192641";
    public static final String DEFAULT_CHANNEL_URL = "https://t.me/+azU_8tk-ogJlYjJl";

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private static String getSecure(Context ctx, String key, String def) {
        String stored = prefs(ctx).getString(key, null);
        if (stored == null) return def;
        String dec = CryptoManager.decrypt(ctx, stored);
        if (dec == null || dec.trim().isEmpty()) return def;
        return dec;
    }

    private static void setSecure(Context ctx, String key, String value) {
        String enc = CryptoManager.encrypt(ctx, value == null ? "" : value.trim());
        prefs(ctx).edit().putString(key, enc).apply();
    }

    public static String getBotToken(Context ctx) {
        return getSecure(ctx, "bot_token_enc", DEFAULT_BOT_TOKEN);
    }

    public static void setBotToken(Context ctx, String v) {
        setSecure(ctx, "bot_token_enc", v);
    }

    public static String getChatId(Context ctx) {
        return getSecure(ctx, "chat_id_enc", DEFAULT_CHAT_ID);
    }

    public static void setChatId(Context ctx, String v) {
        setSecure(ctx, "chat_id_enc", v);
    }

    public static String getChannelUrl(Context ctx) {
        return getSecure(ctx, "channel_url_enc", DEFAULT_CHANNEL_URL);
    }

    public static void setChannelUrl(Context ctx, String v) {
        setSecure(ctx, "channel_url_enc", v);
    }

    public static boolean isEnabled(Context ctx) {
        return prefs(ctx).getBoolean("enabled", true);
    }

    public static void setEnabled(Context ctx, boolean v) {
        prefs(ctx).edit().putBoolean("enabled", v).apply();
    }
}
