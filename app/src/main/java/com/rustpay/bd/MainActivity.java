package com.rustpay.bd;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import android.graphics.BitmapFactory;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private EditText inputBotToken;
    private EditText inputChatId;

    private Switch switchEnabled;
    private TextView statusText;
    private TextView logText;

    private final BroadcastReceiver logReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshLog();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());

        loadConfig();
        refreshLog();
        updateStatus();
        requestSmsPermissionsIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLog();
        updateStatus();
        IntentFilter f = new IntentFilter(LogStore.ACTION_LOG_UPDATED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(logReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(logReceiver, f);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(logReceiver); } catch (Exception ignored) {}
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#F6F7F5"));
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(Color.parseColor("#0A4D41"));
        header.setPadding(dp(22), dp(28), dp(22), dp(28));
        root.addView(header);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(headerRow);

        ImageView logo = new ImageView(this);
        logo.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("𝐑𝐮𝐬𝐭 𝐏𝐚𝐲 logo");
        loadAssetImage(logo, "logo_circle.png");
        headerRow.addView(logo);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tclp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tclp.leftMargin = dp(14);
        titleCol.setLayoutParams(tclp);
        headerRow.addView(titleCol);

        TextView appTitle = new TextView(this);
        appTitle.setText("𝐑𝐮𝐬𝐭 𝐏𝐚𝐲");
        appTitle.setTextColor(Color.parseColor("#F5FAF8"));
        appTitle.setTextSize(24);
        appTitle.setTypeface(Typeface.SERIF, Typeface.BOLD);
        titleCol.addView(appTitle);

        TextView appSub = new TextView(this);
        appSub.setText("@rustpaybd");
        appSub.setTextColor(Color.parseColor("#C7DDD7"));
        appSub.setTextSize(13);
        appSub.setTypeface(Typeface.SERIF, Typeface.BOLD);
        LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        asLp.topMargin = dp(3);
        appSub.setLayoutParams(asLp);
        titleCol.addView(appSub);

        // Content
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));
        root.addView(content);

        // Status card
        LinearLayout statusCard = card();
        content.addView(statusCard, cardLp());

        statusCard.addView(sectionLabel("STATUS"));

        statusText = new TextView(this);
        statusText.setText("Status: checking...");
        statusText.setTextSize(15);
        statusText.setTextColor(Color.parseColor("#14231F"));
        statusText.setLineSpacing(dp(4), 1f);
        statusText.setTypeface(Typeface.SERIF, Typeface.BOLD);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(8);
        statusText.setLayoutParams(stLp);
        statusCard.addView(statusText);

        switchEnabled = new Switch(this);
        switchEnabled.setText("Relay enabled");
        switchEnabled.setChecked(true);
        switchEnabled.setTextSize(16);
        switchEnabled.setTypeface(Typeface.SERIF, Typeface.BOLD);
        switchEnabled.setTextColor(Color.parseColor("#14231F"));
        switchEnabled.setMinHeight(dp(48));
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.topMargin = dp(14);
        switchEnabled.setLayoutParams(swLp);
        switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Config.setEnabled(this, isChecked);
            updateStatus();
        });
        statusCard.addView(switchEnabled);

        // Settings card
        LinearLayout settingsCard = card();
        LinearLayout.LayoutParams scLp = cardLp();
        scLp.topMargin = dp(16);
        content.addView(settingsCard, scLp);

        settingsCard.addView(sectionTitle("Telegram settings"));
        settingsCard.addView(sectionSub("Payment SMS details will be sent to these Telegram chats. Use your DM chat ID and/or channel chat ID (-100...). Bot must be admin in channel."));

        settingsCard.addView(fieldLabel("Bot token", 18));
        inputBotToken = input("123456:ABC-DEF...", false);
        settingsCard.addView(inputBotToken);

        settingsCard.addView(fieldLabel("Chat ID(s) — comma separated", 14));
        inputChatId = input("-1005738192641", false);
        settingsCard.addView(inputChatId);

        // Channel URL removed - using channel ID only

        LinearLayout row1 = buttonRow(18);
        Button btnSave = primaryButton("Save settings");
        Button btnTest = secondaryButton("Send test");
        row1.addView(btnSave, rowBtnLp(0));
        LinearLayout.LayoutParams testLp = rowBtnLp(dp(10));
        row1.addView(btnTest, testLp);
        settingsCard.addView(row1);

        LinearLayout row2 = buttonRow(10);
        Button btnPermission = outlineButton("Grant SMS permission");
        Button btnVerify = outlineButton("Verify channel");
        row2.addView(btnPermission, rowBtnLp(0));
        LinearLayout.LayoutParams vbLp = rowBtnLp(dp(10));
        row2.addView(btnVerify, vbLp);
        settingsCard.addView(row2);

        // Log card
        LinearLayout logCard = card();
        LinearLayout.LayoutParams lcLp = cardLp();
        lcLp.topMargin = dp(16);
        content.addView(logCard, lcLp);

        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        logCard.addView(logHeader);

        TextView logTitle = sectionTitle("Activity log");
        LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        logTitle.setLayoutParams(ltLp);
        logHeader.addView(logTitle);

        Button btnClearLog = outlineButton("Clear");
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        btnClearLog.setLayoutParams(clearLp);
        btnClearLog.setMinWidth(dp(72));
        logHeader.addView(btnClearLog);

        logCard.addView(sectionSub("Recent SMS forwarding results appear here."));

        logText = new TextView(this);
        logText.setText("No logs yet.");
        logText.setTextSize(12);
        logText.setTextColor(Color.parseColor("#334155"));
        logText.setTypeface(Typeface.MONOSPACE, Typeface.NORMAL);
        logText.setLineSpacing(dp(3), 1f);
        logText.setTextIsSelectable(true);
        GradientDrawable logBg = new GradientDrawable();
        logBg.setColor(Color.parseColor("#F7FAF9"));
        logBg.setCornerRadius(dp(10));
        logBg.setStroke(dp(1), Color.parseColor("#E4ECEA"));
        logText.setBackground(logBg);
        logText.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logLp.topMargin = dp(14);
        logText.setLayoutParams(logLp);
        logCard.addView(logText);

        TextView tip = new TextView(this);
        tip.setText("Tip: keep this app installed, allow SMS permission, and disable battery optimization for reliable forwarding.");
        tip.setTextSize(12);
        tip.setTextColor(Color.parseColor("#6B7C77"));
        tip.setTypeface(Typeface.SERIF, Typeface.BOLD);
        tip.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = dp(16);
        tipLp.bottomMargin = dp(10);
        tip.setLayoutParams(tipLp);
        content.addView(tip);

        // Actions
        btnSave.setOnClickListener(v -> saveConfig());
        btnTest.setOnClickListener(v -> sendTest());
        btnPermission.setOnClickListener(v -> requestSmsPermissions());
        btnVerify.setOnClickListener(v -> verifyChannel());
        btnClearLog.setOnClickListener(v -> {
            LogStore.clear(this);
            refreshLog();
            Toast.makeText(this, "Log cleared", Toast.LENGTH_SHORT).show();
        });

        return scroll;
    }

    // --- UI helpers ---

    private LinearLayout card() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), Color.parseColor("#DCE8E5"));
        l.setBackground(bg);
        l.setPadding(dp(18), dp(18), dp(18), dp(18));
        l.setElevation(dp(2));
        return l;
    }

    private LinearLayout.LayoutParams cardLp() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(Color.parseColor("#5E716B"));
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setLetterSpacing(0.05f);
        return t;
    }

    private TextView sectionTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(20);
        t.setTextColor(Color.parseColor("#14231F"));
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        return t;
    }

    private TextView sectionSub(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(Color.parseColor("#5E716B"));
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView fieldLabel(String text, int topDp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(Color.parseColor("#42524E"));
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        t.setLayoutParams(lp);
        return t;
    }

    private EditText input(String hint, boolean uri) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setMinHeight(dp(48));
        e.setBackgroundColor(Color.parseColor("#F7FAF9"));
        e.setPadding(dp(12), dp(12), dp(12), dp(12));
        e.setTextSize(14);
        e.setTextColor(Color.parseColor("#14231F"));
        e.setHintTextColor(Color.parseColor("#8A9A96"));
        e.setInputType(uri ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI : InputType.TYPE_CLASS_TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(6);
        e.setLayoutParams(lp);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#F7FAF9"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#D9E5E1"));
        e.setBackground(bg);
        return e;
    }

    private LinearLayout buttonRow(int topDp) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        r.setLayoutParams(lp);
        return r;
    }

    private LinearLayout.LayoutParams rowBtnLp(int leftMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.leftMargin = leftMarginDp;
        return lp;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(Typeface.SERIF, Typeface.BOLD);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0F6A5A"));
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        return b;
    }

    private Button secondaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(Typeface.SERIF, Typeface.BOLD);
        b.setTextColor(Color.parseColor("#0F6A5A"));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#EDF5F3"));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.parseColor("#CFE0DB"));
        b.setBackground(bg);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        return b;
    }

    private Button outlineButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTypeface(Typeface.SERIF, Typeface.BOLD);
        b.setTextColor(Color.parseColor("#14231F"));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.parseColor("#C9D8D4"));
        b.setBackground(bg);
        b.setPadding(dp(8), dp(8), dp(8), dp(8));
        return b;
    }

    private void loadAssetImage(ImageView view, String name) {
        try {
            InputStream is = getAssets().open(name);
            view.setImageBitmap(BitmapFactory.decodeStream(is));
            is.close();
        } catch (Exception ignored) { }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    // --- existing logic ---

    private void loadConfig() {
        inputBotToken.setText(Config.getBotToken(this));
        inputChatId.setText(Config.getChatId(this));

        switchEnabled.setChecked(Config.isEnabled(this));
    }

    private void saveConfig() {
        Config.setBotToken(this, inputBotToken.getText().toString());
        Config.setChatId(this, inputChatId.getText().toString());

        Config.setEnabled(this, switchEnabled.isChecked());
        updateStatus();
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        boolean hasSms = hasPermission(Manifest.permission.RECEIVE_SMS);
        boolean enabled = Config.isEnabled(this);
        StringBuilder sb = new StringBuilder();
        sb.append("Status: ");
        if (!enabled) sb.append("DISABLED");
        else if (!hasSms) sb.append("NEEDS SMS PERMISSION");
        else sb.append("ACTIVE (waiting for SMS)");
        sb.append("\nSMS permission: ").append(hasSms ? "granted" : "NOT granted");
        sb.append("\nChat ID: ").append(Config.getChatId(this));
        statusText.setText(sb.toString());
    }

    private boolean hasPermission(String perm) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestSmsPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        List<String> needed = new ArrayList<String>();
        if (!hasPermission(Manifest.permission.RECEIVE_SMS)) needed.add(Manifest.permission.RECEIVE_SMS);
        if (!hasPermission(Manifest.permission.READ_SMS)) needed.add(Manifest.permission.READ_SMS);
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), 1001);
    }

    private void requestSmsPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, "Permissions are granted at install time on this Android version.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> needed = new ArrayList<String>();
        needed.add(Manifest.permission.RECEIVE_SMS);
        needed.add(Manifest.permission.READ_SMS);
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        requestPermissions(needed.toArray(new String[0]), 1001);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateStatus();
        boolean smsGranted = hasPermission(Manifest.permission.RECEIVE_SMS);
        if (smsGranted) Toast.makeText(this, "SMS permission granted. Relay is ready.", Toast.LENGTH_SHORT).show();
        else Toast.makeText(this, "SMS permission not granted. The app cannot read payment SMS.", Toast.LENGTH_LONG).show();
    }

    private void sendTest() {
        saveConfig();
        final String token = Config.getBotToken(this);
        final String chatId = Config.getChatId(this);
        final String msg = "✅ " + SmsParser.serifBold("Rust Pay test")
                + "\n\n" + SmsParser.serifBold("This is a test message from your Rust Pay app.")
                + "\n" + SmsParser.serifBold("If you see this, Telegram forwarding is working.")
                + "\n\n" + SmsParser.serifBold("Chat ID:") + " " + SmsParser.escape(chatId);
        Toast.makeText(this, "Sending test message...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final TelegramSender.SendResult result = TelegramSender.send(token, chatId, msg);
            runOnUiThread(() -> {
                if (result.ok) {
                    LogStore.append(MainActivity.this, "✅ TEST", "Test message sent to Telegram", "Chat ID: " + chatId);
                    Toast.makeText(MainActivity.this, "Test sent successfully!", Toast.LENGTH_SHORT).show();
                } else {
                    LogStore.append(MainActivity.this, "❌ TEST FAILED", "Could not send test message", result.error);
                    Toast.makeText(MainActivity.this, "Failed: " + result.error, Toast.LENGTH_LONG).show();
                }
                refreshLog();
                updateStatus();
            });
        }).start();
    }

    private void verifyChannel() {
        saveConfig();
        final String token = Config.getBotToken(this);
        final String chatId = Config.getChatId(this).trim();
        if (token.isEmpty() || chatId.isEmpty()) {
            Toast.makeText(this, "Bot token and Chat ID required", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Verifying channel...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String resultMsg;
            boolean ok = false;
            HttpURLConnection conn = null;
            try {
                String target = chatId.split("[,\\s]+")[0].trim();
                URL url = new URL("https://api.telegram.org/bot" + token.trim() + "/getChat?chat_id=" + java.net.URLEncoder.encode(target, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                int code = conn.getResponseCode();
                java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is, java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line; while ((line = br.readLine()) != null) sb.append(line);
                br.close();
                String body = sb.toString();
                if (code >= 200 && code < 300 && body.contains("\"ok\":true")) {
                    String title = extractJsonValue(body, "title");
                    String username = extractJsonValue(body, "username");
                    String type = extractJsonValue(body, "type");
                    String id = extractJsonValue(body, "id");
                    StringBuilder info = new StringBuilder();
                    info.append("✅ Channel verified");
                    if (title != null) info.append("\nName: ").append(title);
                    if (username != null) info.append("\nUsername: @").append(username);
                    if (type != null) info.append("\nType: ").append(type);
                    if (id != null) info.append("\nID: ").append(id);
                    resultMsg = info.toString();
                    ok = true;
                } else {
                    resultMsg = "❌ Verify failed: " + body;
                }
            } catch (Exception e) {
                resultMsg = "❌ Error: " + e.getClass().getSimpleName() + ": " + e.getMessage();
            } finally {
                if (conn != null) conn.disconnect();
            }
            final String msg = resultMsg;
            final boolean success = ok;
            runOnUiThread(() -> {
                LogStore.append(MainActivity.this, success ? "✅ VERIFIED" : "❌ VERIFY FAILED", "Channel verification", msg);
                refreshLog();
                Toast.makeText(MainActivity.this, success ? "Channel verified" : "Verification failed", Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private String extractJsonValue(String json, String key) {
        String needle = "\"" + key + "\":";
        int i = json.indexOf(needle);
        if (i < 0) return null;
        int start = i + needle.length();
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
        if (start >= json.length()) return null;
        if (json.charAt(start) == '"') {
            start++;
            StringBuilder sb = new StringBuilder();
            while (start < json.length()) {
                char c = json.charAt(start++);
                if (c == '\\') {
                    if (start < json.length()) { sb.append(json.charAt(start++)); }
                } else if (c == '"') break;
                else sb.append(c);
            }
            return sb.toString();
        } else {
            int end = start;
            while (end < json.length() && "-0123456789".indexOf(json.charAt(end)) >= 0) end++;
            if (end > start) return json.substring(start, end);
        }
        return null;
    }

    private void refreshLog() {
        if (logText != null) logText.setText(LogStore.getAllText(this));
    }
}
