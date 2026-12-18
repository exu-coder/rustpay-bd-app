package com.rustpay.bd;

import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class TelegramSender {
    private static final String TAG = "RustPay";

    public static SendResult send(String botToken, String chatId, String text) {
        SendResult result = new SendResult();
        if (botToken == null || botToken.trim().isEmpty()) {
            result.ok = false;
            result.error = "Bot token is empty";
            return result;
        }
        if (chatId == null || chatId.trim().isEmpty()) {
            result.ok = false;
            result.error = "Chat ID is empty";
            return result;
        }

        List<String> targets = parseTargets(chatId);
        if (targets.isEmpty()) {
            result.ok = false;
            result.error = "No valid chat ID";
            return result;
        }

        boolean anyOk = false;
        StringBuilder errors = new StringBuilder();
        for (String target : targets) {
            SendResult r = sendOne(botToken.trim(), target, text);
            if (r.ok) {
                anyOk = true;
            } else {
                if (errors.length() > 0) errors.append(" | ");
                errors.append(target).append(": ").append(r.error);
            }
        }

        result.ok = anyOk;
        result.error = errors.length() == 0 ? null : errors.toString();
        return result;
    }

    private static List<String> parseTargets(String chatId) {
        List<String> out = new ArrayList<String>();
        String[] parts = chatId.split("[,\\n\\s]+");
        for (String p : parts) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static SendResult sendOne(String botToken, String chatId, String text) {
        SendResult result = new SendResult();
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://api.telegram.org/bot" + botToken + "/sendMessage");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");

            String payload = "{"
                    + "\"chat_id\":" + jsonString(chatId) + ","
                    + "\"text\":" + jsonString(text) + ","
                    + "\"parse_mode\":\"HTML\","
                    + "\"disable_web_page_preview\":true"
                    + "}";

            byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = conn.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(is);

            if (code >= 200 && code < 300 && body.contains("\"ok\":true")) {
                result.ok = true;
                result.error = null;
            } else {
                result.ok = false;
                result.error = "HTTP " + code + ": " + trimForLog(body);
            }
        } catch (Exception e) {
            Log.e(TAG, "Telegram send failed", e);
            result.ok = false;
            result.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        } finally {
            if (conn != null) conn.disconnect();
        }
        return result;
    }

    public static class SendResult {
        public boolean ok;
        public String error;
    }

    private static String jsonString(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\': sb.append("\\\\"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        sb.append("\"");
        return sb.toString();
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        br.close();
        return sb.toString();
    }

    private static String trimForLog(String s) {
        if (s == null) return "";
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 400 ? s.substring(0, 400) + "..." : s;
    }
}
