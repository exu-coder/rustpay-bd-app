package com.rustpay.bd;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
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
import android.widget.Space;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private EditText inputBotToken;
    private EditText inputChatId;
    private TextView statusText;
    private TextView logText;
    private LinearLayout channelDetailsPanel;
    private TextView channelNameVal;
    private TextView channelIdVal;
    private TextView channelTypeVal;
    private TextView channelStatusVal;
    private View toggleSwitch;
    private boolean relayEnabled = true;

    private final BroadcastReceiver logReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) { refreshLog(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());
        loadConfig();
        refreshLog();
        updateStatus();
        requestSmsPermissionsIfNeeded();

        if (Config.isEnabled(this)) {
            RelayService.start(this);
            RelayService.scheduleWatchdog(this, 60 * 1000L);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLog();
        updateStatus();
        if (Config.isEnabled(this)) {
            RelayService.start(this);
            RelayService.scheduleWatchdog(this, 5 * 1000L);
            RelayJobService.schedule(this);
            new Thread(() -> SmsInboxWatcher.checkNow(getApplicationContext())).start();
        }
        IntentFilter f = new IntentFilter(LogStore.ACTION_LOG_UPDATED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(logReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(logReceiver, f);
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(logReceiver); } catch (Exception ignored) {}
    }

    private View buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0B5345"));
        try {
            InputStream is = getAssets().open("bc.jpg");
            BitmapDrawable bd = new BitmapDrawable(getResources(), BitmapFactory.decodeStream(is));
            root.setBackground(bd);
            is.close();
        } catch (Exception ignored) {
            try {
                InputStream is2 = getAssets().open("bc.png");
                BitmapDrawable bd2 = new BitmapDrawable(getResources(), BitmapFactory.decodeStream(is2));
                root.setBackground(bd2);
                is2.close();
            } catch (Exception ignored2) {}
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padH = dp(18);
        content.setPadding(padH, dp(22), padH, dp(40));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        Typeface tf = getTemplateFont();

        // Status card
        LinearLayout statusCard = glassCard();
        content.addView(statusCard, cardLp(0));

        statusCard.addView(label("STATUS", tf));
        statusText = bodyText("Status: checking...", tf);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(-1,-2);
        stlp.bottomMargin = dp(20);
        statusText.setLayoutParams(stlp);
        statusCard.addView(statusText);

        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        statusCard.addView(toggleRow);

        TextView toggleLabel = new TextView(this);
        toggleLabel.setText("Relay enabled");
        toggleLabel.setTextColor(Color.WHITE);
        toggleLabel.setTextSize(16);
        toggleLabel.setTypeface(tf);
        toggleLabel.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        toggleRow.addView(toggleLabel);

        toggleSwitch = makeToggle(tf);
        toggleRow.addView(toggleSwitch);

        // Settings card
        LinearLayout settingsCard = glassCard();
        content.addView(settingsCard, cardLp(dp(20)));

        TextView cardTitle = new TextView(this);
        cardTitle.setText("Telegram settings");
        cardTitle.setTextColor(Color.WHITE);
        cardTitle.setTextSize(19);
        cardTitle.setTypeface(tf);
        settingsCard.addView(cardTitle);

        TextView desc = new TextView(this);
        desc.setText("Payment SMS details will be sent to these Telegram chats. Use your channel chat ID (-100...). Bot must be admin in channel.");
        desc.setTextColor(Color.parseColor("#E0FFFFFF"));
        desc.setTextSize(13);
        desc.setTypeface(tf);
        desc.setLineSpacing(dp(2),1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1,-2);
        dlp.topMargin = dp(8); dlp.bottomMargin = dp(18);
        desc.setLayoutParams(dlp);
        settingsCard.addView(desc);

        settingsCard.addView(fieldLabel("Bot token", tf));
        inputBotToken = glassInput("9204698147:AAHYWwxgrez9wTCY75_wzT29cdyni", tf);
        settingsCard.addView(inputBotToken);

        settingsCard.addView(fieldLabel("Chat ID (channel)", tf));
        inputChatId = glassInput("-1005738192641", tf);
        settingsCard.addView(inputChatId);

        // Buttons grid
        LinearLayout grid1 = new LinearLayout(this);
        grid1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g1 = new LinearLayout.LayoutParams(-1,-2); g1.topMargin = dp(20);
        grid1.setLayoutParams(g1);
        settingsCard.addView(grid1);

        Button btnSave = primaryBtn("Save settings", tf);
        Button btnTest = secondaryBtn("Send test", tf);
        grid1.addView(btnSave, gridBtnLp(0));
        grid1.addView(btnTest, gridBtnLp(dp(14)));

        LinearLayout grid2 = new LinearLayout(this);
        grid2.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g2 = new LinearLayout.LayoutParams(-1,-2); g2.topMargin = dp(14);
        grid2.setLayoutParams(g2);
        settingsCard.addView(grid2);

        Button btnPermission = outlineBtn("Grant SMS\npermission", tf);
        Button btnVerify = outlineBtn("Verify channel", tf);
        grid2.addView(btnPermission, gridBtnLp(0));
        grid2.addView(btnVerify, gridBtnLp(dp(14)));

        LinearLayout grid3 = new LinearLayout(this);
        grid3.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g3 = new LinearLayout.LayoutParams(-1,-2); g3.topMargin = dp(14);
        grid3.setLayoutParams(g3);
        settingsCard.addView(grid3);

        Button btnKeepAlive = primaryBtn("Keep alive\n(background)", tf);
        Button btnRetry = outlineBtn("Retry queue", tf);
        grid3.addView(btnKeepAlive, gridBtnLp(0));
        grid3.addView(btnRetry, gridBtnLp(dp(14)));

        LinearLayout grid4 = new LinearLayout(this);
        grid4.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams g4 = new LinearLayout.LayoutParams(-1,-2); g4.topMargin = dp(14);
        grid4.setLayoutParams(g4);
        settingsCard.addView(grid4);

        Button btnAutoStart = primaryBtn("Auto-start\nsettings", tf);
        Button btnAppInfo = outlineBtn("App info", tf);
        grid4.addView(btnAutoStart, gridBtnLp(0));
        grid4.addView(btnAppInfo, gridBtnLp(dp(14)));

        // Channel details panel
        channelDetailsPanel = new LinearLayout(this);
        channelDetailsPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(Color.parseColor("#2EFFFFFF"));
        panelBg.setCornerRadius(dp(14));
        channelDetailsPanel.setBackground(panelBg);
        channelDetailsPanel.setPadding(dp(16), dp(16), dp(16), dp(16));
        channelDetailsPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams cdp = new LinearLayout.LayoutParams(-1,-2); cdp.topMargin = dp(18);
        channelDetailsPanel.setLayoutParams(cdp);
        settingsCard.addView(channelDetailsPanel);

        TextView cdTitle = new TextView(this);
        cdTitle.setText("VERIFIED CHANNEL DETAILS");
        cdTitle.setTextColor(Color.parseColor("#D1FAE5"));
        cdTitle.setTextSize(13);
        cdTitle.setTypeface(tf);
        LinearLayout.LayoutParams cdt = new LinearLayout.LayoutParams(-1,-2); cdt.bottomMargin = dp(8);
        cdTitle.setLayoutParams(cdt);
        channelDetailsPanel.addView(cdTitle);

        channelNameVal = detailRow(channelDetailsPanel, "Channel Name:", "-", tf, false);
        channelIdVal = detailRow(channelDetailsPanel, "Chat ID:", "-", tf, false);
        channelTypeVal = detailRow(channelDetailsPanel, "Channel Type:", "-", tf, false);
        channelStatusVal = detailRow(channelDetailsPanel, "Status:", "-", tf, true);

        // Activity log card
        LinearLayout logCard = glassCard();
        content.addView(logCard, cardLp(dp(20)));

        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        logCard.addView(logHeader);

        TextView logTitle = new TextView(this);
        logTitle.setText("Activity log");
        logTitle.setTextColor(Color.parseColor("#BFFFFFFF"));
        logTitle.setTextSize(18);
        logTitle.setTypeface(tf);
        logTitle.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        logHeader.addView(logTitle);

        Button btnClear = new Button(this);
        btnClear.setText("Clear");
        btnClear.setAllCaps(false);
        btnClear.setTextColor(Color.parseColor("#DDFFFFFF"));
        btnClear.setTextSize(14);
        btnClear.setTypeface(tf);
        GradientDrawable clearBg = new GradientDrawable();
        clearBg.setColor(Color.parseColor("#2EFFFFFF"));
        clearBg.setCornerRadius(dp(12));
        btnClear.setBackground(clearBg);
        btnClear.setPadding(dp(18), dp(10), dp(18), dp(10));
        logHeader.addView(btnClear, new LinearLayout.LayoutParams(-2,-2));

        TextView logSub = new TextView(this);
        logSub.setText("Recent SMS forwarding results appear here.");
        logSub.setTextColor(Color.parseColor("#A6FFFFFF"));
        logSub.setTextSize(13);
        logSub.setTypeface(tf);
        LinearLayout.LayoutParams lslp = new LinearLayout.LayoutParams(-1,-2); lslp.topMargin = dp(10);
        logSub.setLayoutParams(lslp);
        logCard.addView(logSub);

        logText = new TextView(this);
        logText.setText("No logs yet.");
        logText.setTextSize(12);
        logText.setTextColor(Color.parseColor("#E8FFFFFF"));
        logText.setTypeface(getTemplateFont());
        logText.setLineSpacing(dp(3),1f);
        logText.setTextIsSelectable(true);
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(-1,-2); logLp.topMargin = dp(14);
        logText.setLayoutParams(logLp);
        logCard.addView(logText);

        // actions
        btnSave.setOnClickListener(v -> saveConfig());
        btnTest.setOnClickListener(v -> sendTest());
        btnPermission.setOnClickListener(v -> requestSmsPermissions());
        btnKeepAlive.setOnClickListener(v -> requestKeepAlive());
        btnRetry.setOnClickListener(v -> retryQueueNow());
        btnAutoStart.setOnClickListener(v -> openAutoStartSettings());
        btnAppInfo.setOnClickListener(v -> openAppInfo());
        btnVerify.setOnClickListener(v -> verifyChannel());
        btnClear.setOnClickListener(v -> { LogStore.clear(this); refreshLog(); Toast.makeText(this, "Log cleared", Toast.LENGTH_SHORT).show(); });

        return root;
    }

    private TextView detailRow(LinearLayout parent, String label, String value, Typeface tf, boolean accent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1,-2); rlp.topMargin = dp(6);
        row.setLayoutParams(rlp);
        parent.addView(row);

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextColor(Color.parseColor("#C7FFFFFF"));
        l.setTextSize(13);
        l.setTypeface(tf);
        l.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1f));
        row.addView(l);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextColor(accent ? Color.parseColor("#6EE7B7") : Color.WHITE);
        v.setTextSize(13);
        v.setTypeface(tf);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(-2,-2));
        return v;
    }

    private View makeToggle(Typeface tf) {
        FrameLayout wrap = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#99FFFFFF"));
        bg.setCornerRadius(dp(999));
        wrap.setBackground(bg);
        wrap.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(28)));

        final View knob = new View(this);
        GradientDrawable kbg = new GradientDrawable();
        kbg.setShape(GradientDrawable.OVAL);
        kbg.setColor(Color.parseColor("#F2FFFFFF"));
        knob.setBackground(kbg);
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams(dp(22), dp(22));
        klp.leftMargin = dp(3); klp.topMargin = dp(3);
        knob.setLayoutParams(klp);
        wrap.addView(knob);

        wrap.setOnClickListener(v -> {
            relayEnabled = !relayEnabled;
            Config.setEnabled(this, relayEnabled);
            applyToggleVisual(wrap, knob, relayEnabled);
            if (relayEnabled) {
                RelayService.start(this);
                RelayService.scheduleWatchdog(this, 60 * 1000L);
            } else {
                RelayService.stop(this);
            }
            updateStatus();
        });
        // initial
        wrap.post(() -> applyToggleVisual(wrap, knob, Config.isEnabled(this)));
        toggleSwitch = wrap; // keep ref
        return wrap;
    }

    private void applyToggleVisual(View wrap, View knob, boolean on) {
        relayEnabled = on;
        GradientDrawable bg = (GradientDrawable) wrap.getBackground();
        bg.setColor(on ? Color.parseColor("#99FFFFFF") : Color.parseColor("#38FFFFFF"));
        FrameLayout.LayoutParams klp = (FrameLayout.LayoutParams) knob.getLayoutParams();
        klp.leftMargin = on ? dp(25) : dp(3);
        klp.topMargin = dp(3);
        knob.setLayoutParams(klp);
    }

    private LinearLayout glassCard() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.parseColor("#47FFFFFF"), Color.parseColor("#1AFFFFFF"), Color.parseColor("#2EFFFFFF")});
        bg.setCornerRadius(dp(22));
        bg.setStroke(dp(1), Color.parseColor("#40FFFFFF"));
        l.setBackground(bg);
        l.setPadding(dp(20), dp(22), dp(20), dp(22));
        return l;
    }

    private LinearLayout.LayoutParams cardLp(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin = top;
        return lp;
    }

    private TextView label(String text, Typeface tf) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#D9FFFFFF"));
        t.setTextSize(13);
        t.setTypeface(tf);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin = dp(12);
        t.setLayoutParams(lp);
        return t;
    }

    private TextView bodyText(String text, Typeface tf) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(15);
        t.setTypeface(tf);
        t.setLineSpacing(dp(4),1f);
        return t;
    }

    private TextView fieldLabel(String text, Typeface tf) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor("#E6FFFFFF"));
        t.setTextSize(13);
        t.setTypeface(tf);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,-2); lp.bottomMargin = dp(8); lp.topMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private EditText glassInput(String hint, Typeface tf) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.parseColor("#99FFFFFF"));
        e.setTextColor(Color.WHITE);
        e.setTextSize(13);
        e.setTypeface(tf);
        e.setSingleLine(true);
        e.setPadding(dp(14), dp(14), dp(14), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#2EFFFFFF"));
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), Color.parseColor("#33FFFFFF"));
        e.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin = dp(14);
        e.setLayoutParams(lp);
        return e;
    }

    private LinearLayout.LayoutParams gridBtnLp(int left) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(54), 1f);
        lp.leftMargin = left;
        return lp;
    }

    private Button primaryBtn(String text, Typeface tf) { return styledBtn(text, tf, "#3DFFFFFF", "#80FFFFFF"); }
    private Button secondaryBtn(String text, Typeface tf) { return styledBtn(text, tf, "#3DFFFFFF", "#80FFFFFF"); }
    private Button outlineBtn(String text, Typeface tf) { return styledBtn(text, tf, "#3DFFFFFF", "#80FFFFFF"); }

    private Button styledBtn(String text, Typeface tf, String bgColor, String stroke) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(tf);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgColor));
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.parseColor(stroke));
        b.setBackground(bg);
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        return b;
    }

    private Typeface getTemplateFont() {
        try { return Typeface.createFromAsset(getAssets(), "fonts/LibreBaskerville-BoldItalic.ttf"); }
        catch (Exception e) { return Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC); }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    // --- logic ---
    private void loadConfig() {
        inputBotToken.setText(Config.getBotToken(this));
        inputChatId.setText(Config.getChatId(this));
        relayEnabled = Config.isEnabled(this);
        // toggle visual applied in post
    }

    private void saveConfig() {
        Config.setBotToken(this, inputBotToken.getText().toString());
        Config.setChatId(this, inputChatId.getText().toString());
        Config.setEnabled(this, relayEnabled);
        if (relayEnabled) {
            RelayService.start(this);
            RelayService.scheduleWatchdog(this, 60 * 1000L);
        } else {
            RelayService.stop(this);
        }
        updateStatus();
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        boolean hasSms = hasPermission(Manifest.permission.RECEIVE_SMS);
        boolean enabled = Config.isEnabled(this);
        relayEnabled = enabled;
        StringBuilder sb = new StringBuilder();
        sb.append("Status: ");
        if (!enabled) sb.append("DISABLED");
        else if (!hasSms) sb.append("NEEDS SMS PERMISSION");
        else sb.append("ACTIVE (waiting for SMS)");
        sb.append("\nSMS permission: ").append(hasSms ? "granted" : "NOT granted");
        sb.append("\nChat ID: ").append(Config.getChatId(this));
        sb.append("\nBackground service: ").append(RelayService.isRunning() ? "RUNNING" : "stopped");
        sb.append("\nBattery optimization: ").append(isIgnoringBatteryOptimizations() ? "ignored (protected)" : "ON (may stop app)");
        int queued = PendingQueue.size(this);
        sb.append("\nQueued retries: ").append(queued);
        statusText.setText(sb.toString());
        // sync toggle if built
        if (toggleSwitch instanceof FrameLayout) {
            FrameLayout wrap = (FrameLayout) toggleSwitch;
            if (wrap.getChildCount() > 0) applyToggleVisual(wrap, wrap.getChildAt(0), enabled);
        }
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
        if (Build.VERSION.SDK_INT >= 33 && !hasPermission(Manifest.permission.POST_NOTIFICATIONS)) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!needed.isEmpty()) requestPermissions(needed.toArray(new String[0]), 1001);
    }

    private void requestSmsPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) { Toast.makeText(this, "Granted at install time on this Android version.", Toast.LENGTH_SHORT).show(); return; }
        List<String> needed = new ArrayList<String>();
        needed.add(Manifest.permission.RECEIVE_SMS); needed.add(Manifest.permission.READ_SMS);
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS);
        requestPermissions(needed.toArray(new String[0]), 1001);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateStatus();
        Toast.makeText(this, hasPermission(Manifest.permission.RECEIVE_SMS) ? "SMS permission granted." : "SMS permission not granted.", Toast.LENGTH_LONG).show();
        if (hasPermission(Manifest.permission.RECEIVE_SMS) && Config.isEnabled(this)) {
            RelayService.start(this);
            RelayService.scheduleWatchdog(this, 60 * 1000L);
        }
    }

    private boolean isIgnoringBatteryOptimizations() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    private void requestKeepAlive() {
        RelayService.start(this);
        RelayService.scheduleWatchdog(this, 30 * 1000L);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isIgnoringBatteryOptimizations()) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
                    Toast.makeText(this, "Allow Rust Pay to run in the background...", Toast.LENGTH_LONG).show();
                showBackgroundGuide();
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception ignored) {
                    Toast.makeText(this, "Open Settings > Battery > Unrestricted for Rust Pay.", Toast.LENGTH_LONG).show();
                }
            }
        } else {
            Toast.makeText(this, "Background protection is already active.", Toast.LENGTH_SHORT).show();
        }
        updateStatus();
    }

    private void openAppInfo() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings > Apps > Rust Pay", Toast.LENGTH_LONG).show();
        }
    }

    private void openAutoStartSettings() {
        // OEM auto-start / background-run pages (ColorOS / OPPO / Realme / OnePlus first).
        String[][] candidates = new String[][] {
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"},
                {"com.coloros.oppoguardelf", "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.coloros.safecenter", "com.coloros.oppoguardelf.permission.startup.StartupAppListActivity"},
                {"com.oplus.battery", "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity"},
                {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"},
                {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"},
                {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"},
                {"com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"}
        };
        for (String[] c : candidates) {
            try {
                Intent i = new Intent();
                i.setClassName(c[0], c[1]);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        // Fallback: app details page where battery/background options live.
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
            Toast.makeText(this, "Open Battery / Background settings and allow background activity for Rust Pay.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Open Settings > Apps > Rust Pay and allow background activity.", Toast.LENGTH_LONG).show();
        }
    }

    private void showBackgroundGuide() {
        try {
            new AlertDialog.Builder(this)
                    .setTitle("Keep Rust Pay running in background")
                    .setMessage("On ColorOS / OPPO / Realme / OnePlus phones, Android freezes apps in the background unless these are enabled:\n\n"
                            + "1. Allow background activity (Battery > App battery management > Rust Pay > Allow background activity / Unrestricted)\n"
                            + "2. Auto-launch / Auto-start: allow Rust Pay\n"
                            + "3. Lock the app in Recents (open Recents, tap Rust Pay > Lock)\n\n"
                            + "Tap 'Auto-start settings' below and enable Rust Pay in the list.")
                    .setPositiveButton("Auto-start settings", (d, w) -> openAutoStartSettings())
                    .setNeutralButton("Battery settings", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    })
                    .setNegativeButton("Close", null)
                    .show();
        } catch (Exception ignored) {
        }
    }

    private void retryQueueNow() {
        final int before = PendingQueue.size(this);
        if (before == 0) {
            Toast.makeText(this, "Nothing queued. All messages were delivered.", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Retrying " + before + " queued message(s)...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            PendingQueue.flush(MainActivity.this);
            runOnUiThread(() -> {
                refreshLog();
                updateStatus();
                Toast.makeText(MainActivity.this, "Queued left: " + PendingQueue.size(MainActivity.this), Toast.LENGTH_SHORT).show();
            });
        }).start();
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
                refreshLog(); updateStatus();
            });
        }).start();
    }

    private void verifyChannel() {
        saveConfig();
        final String token = Config.getBotToken(this);
        final String chatId = Config.getChatId(this).trim();
        if (token.isEmpty() || chatId.isEmpty()) { Toast.makeText(this, "Bot token and Chat ID required", Toast.LENGTH_SHORT).show(); return; }
        Toast.makeText(this, "Verifying channel...", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            String resultMsg; boolean ok = false; String title=null, username=null, type=null, id=null;
            HttpURLConnection conn = null;
            try {
                String target = chatId.split("[,\\s]+")[0].trim();
                URL url = new URL("https://api.telegram.org/bot" + token.trim() + "/getChat?chat_id=" + URLEncoder.encode(target, "UTF-8"));
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15000); conn.setReadTimeout(20000);
                int code = conn.getResponseCode();
                InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
                BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder(); String line; while ((line = br.readLine()) != null) sb.append(line); br.close();
                String body = sb.toString();
                if (code >= 200 && code < 300 && body.contains("\"ok\":true")) {
                    title = extractJsonValue(body, "title");
                    username = extractJsonValue(body, "username");
                    type = extractJsonValue(body, "type");
                    id = extractJsonValue(body, "id");
                    StringBuilder info = new StringBuilder();
                    info.append("✅ Channel verified");
                    if (title != null) info.append("\nName: ").append(title);
                    if (username != null) info.append("\nUsername: @").append(username);
                    if (type != null) info.append("\nType: ").append(type);
                    if (id != null) info.append("\nID: ").append(id);
                    resultMsg = info.toString(); ok = true;
                } else { resultMsg = "❌ Verify failed: " + body; }
            } catch (Exception e) { resultMsg = "❌ Error: " + e.getClass().getSimpleName() + ": " + e.getMessage(); }
            finally { if (conn != null) conn.disconnect(); }
            final String msg = resultMsg; final boolean success = ok;
            final String fTitle=title, fId=id, fType=type;
            runOnUiThread(() -> {
                LogStore.append(MainActivity.this, success ? "✅ VERIFIED" : "❌ VERIFY FAILED", "Channel verification", msg);
                refreshLog();
                channelDetailsPanel.setVisibility(View.VISIBLE);
                channelNameVal.setText(fTitle != null ? fTitle : "-");
                channelIdVal.setText(fId != null ? fId : chatId);
                channelTypeVal.setText(fType != null ? fType : "-");
                channelStatusVal.setText(success ? "Verified ✓" : "Failed");
                channelStatusVal.setTextColor(success ? Color.parseColor("#6EE7B7") : Color.parseColor("#FCA5A5"));
                Toast.makeText(MainActivity.this, success ? "Channel verified" : "Verification failed", Toast.LENGTH_LONG).show();
            });
        }).start();
    }

    private String extractJsonValue(String json, String key) {
        String needle = "\"" + key + "\":";
        int i = json.indexOf(needle); if (i < 0) return null;
        int start = i + needle.length();
        while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
        if (start >= json.length()) return null;
        if (json.charAt(start) == '"') {
            start++; StringBuilder sb = new StringBuilder();
            while (start < json.length()) {
                char c = json.charAt(start++);
                if (c == '\\') {
                    if (start >= json.length()) break;
                    char n = json.charAt(start++);
                    if (n == 'u' && start + 4 <= json.length()) {
                        String hex = json.substring(start, start + 4);
                        try {
                            int code = Integer.parseInt(hex, 16);
                            sb.append((char) code);
                        } catch (Exception e) {
                            sb.append("\\u").append(hex);
                        }
                        start += 4;
                    } else if (n == '"') sb.append('"');
                    else if (n == '\\') sb.append('\\');
                    else if (n == '/') sb.append('/');
                    else if (n == 'n') sb.append('\n');
                    else if (n == 'r') sb.append('\r');
                    else if (n == 't') sb.append('\t');
                    else sb.append(n);
                } else if (c == '"') break;
                else sb.append(c);
            }
            return sb.toString();
        } else {
            int end = start; while (end < json.length() && "-0123456789".indexOf(json.charAt(end)) >= 0) end++;
            if (end > start) return json.substring(start, end);
        }
        return null;
    }

    private void refreshLog() { if (logText != null) logText.setText(LogStore.getAllText(this)); }
}
