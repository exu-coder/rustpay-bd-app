package com.smsrelay.payment;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private EditText inputBotToken;
    private EditText inputChatId;
    private EditText inputChannelUrl;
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
        setContentView(R.layout.activity_main);

        inputBotToken = findViewById(R.id.inputBotToken);
        inputChatId = findViewById(R.id.inputChatId);
        inputChannelUrl = findViewById(R.id.inputChannelUrl);
        switchEnabled = findViewById(R.id.switchEnabled);
        statusText = findViewById(R.id.statusText);
        logText = findViewById(R.id.logText);

        Button btnSave = findViewById(R.id.btnSave);
        Button btnTest = findViewById(R.id.btnTest);
        Button btnPermission = findViewById(R.id.btnPermission);
        Button btnOpenChannel = findViewById(R.id.btnOpenChannel);
        Button btnClearLog = findViewById(R.id.btnClearLog);

        loadConfig();
        refreshLog();
        updateStatus();

        btnSave.setOnClickListener(v -> saveConfig());
        btnTest.setOnClickListener(v -> sendTest());
        btnPermission.setOnClickListener(v -> requestSmsPermissions());
        btnOpenChannel.setOnClickListener(v -> openChannel());
        btnClearLog.setOnClickListener(v -> {
            LogStore.clear(this);
            refreshLog();
            Toast.makeText(this, "Log cleared", Toast.LENGTH_SHORT).show();
        });

        switchEnabled.setOnCheckedChangeListener((buttonView, isChecked) -> {
            Config.setEnabled(this, isChecked);
            updateStatus();
        });

        // Ask for permission on first open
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
        try {
            unregisterReceiver(logReceiver);
        } catch (Exception ignored) {
        }
    }

    private void loadConfig() {
        inputBotToken.setText(Config.getBotToken(this));
        inputChatId.setText(Config.getChatId(this));
        inputChannelUrl.setText(Config.getChannelUrl(this));
        switchEnabled.setChecked(Config.isEnabled(this));
    }

    private void saveConfig() {
        Config.setBotToken(this, inputBotToken.getText().toString());
        Config.setChatId(this, inputChatId.getText().toString());
        Config.setChannelUrl(this, inputChannelUrl.getText().toString());
        Config.setEnabled(this, switchEnabled.isChecked());
        updateStatus();
        Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show();
    }

    private void updateStatus() {
        boolean hasSms = hasPermission(Manifest.permission.RECEIVE_SMS);
        boolean enabled = Config.isEnabled(this);
        StringBuilder sb = new StringBuilder();
        sb.append("Status: ");
        if (!enabled) {
            sb.append("DISABLED");
        } else if (!hasSms) {
            sb.append("NEEDS SMS PERMISSION");
        } else {
            sb.append("ACTIVE (waiting for SMS)");
        }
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
        if (!needed.isEmpty()) {
            requestPermissions(needed.toArray(new String[0]), 1001);
        }
    }

    private void requestSmsPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, "Permissions are granted at install time on this Android version.", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> needed = new ArrayList<String>();
        needed.add(Manifest.permission.RECEIVE_SMS);
        needed.add(Manifest.permission.READ_SMS);
        if (Build.VERSION.SDK_INT >= 33) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        requestPermissions(needed.toArray(new String[0]), 1001);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        updateStatus();
        boolean smsGranted = hasPermission(Manifest.permission.RECEIVE_SMS);
        if (smsGranted) {
            Toast.makeText(this, "SMS permission granted. Relay is ready.", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "SMS permission not granted. The app cannot read payment SMS.", Toast.LENGTH_LONG).show();
        }
    }

    private void sendTest() {
        saveConfig();
        final String token = Config.getBotToken(this);
        final String chatId = Config.getChatId(this);
        final String msg = "✅ <b>SMS Payment Relay test</b>\n\nThis is a test message from your SMS Relay app.\nIf you see this, Telegram forwarding is working.\n\nChat ID: <code>" + SmsParser.escape(chatId) + "</code>";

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

    private void openChannel() {
        String url = inputChannelUrl.getText().toString().trim();
        if (url.isEmpty()) url = Config.getChannelUrl(this);
        if (url.isEmpty()) {
            Toast.makeText(this, "Channel URL is empty", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "Could not open URL: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void refreshLog() {
        if (logText != null) {
            logText.setText(LogStore.getAllText(this));
        }
    }
}
