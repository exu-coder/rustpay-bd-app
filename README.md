# SMS Payment Relay (Native Android App)

Native Android app that listens for incoming payment SMS (bKash, Nagad, Rocket, Upay, bank), parses the **TrxID/amount**, and forwards it to your Telegram bot.

## Pre-configured defaults

The app is pre-filled with the values you provided:

- **Bot token:** `9204698147:AAHYWwxgrez9wTCY75_wzT29cdyniSiAgzw`
- **Chat ID:** `8379062893`
- **Channel URL:** `https://t.me/+azU_8tk-ogJlYjJl`

You can change these anytime inside the app and tap **Save Settings**.

## What it does

1. Receives incoming SMS on the phone (`SMS_RECEIVED`).
2. Parses provider, TrxID, amount, and sender from the message.
3. Sends a formatted message to your Telegram bot chat via `https://api.telegram.org/bot<token>/sendMessage`.
4. Shows a local activity log so you can confirm what was forwarded.

## Build the APK

### Option A — Android Studio (recommended)

1. Open the `android/` folder in **Android Studio**.
2. Let Gradle sync.
3. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Install the generated APK on your phone.

### Option B — Command line (Gradle)

```bash
cd android
./gradlew assembleDebug
```

The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## Install & use

1. Install the APK on the Android phone that receives the payment SMS.
2. Open **SMS Payment Relay**.
3. Tap **Grant SMS Permission** and allow SMS access.
4. Confirm the Bot Token and Chat ID are correct.
5. Tap **Send Test** — you should receive a test message in Telegram.
6. When a real payment SMS arrives, the app will parse it and forward it automatically.

## Permissions

- `RECEIVE_SMS` / `READ_SMS` — to read incoming payment SMS.
- `INTERNET` — to send the message to Telegram.
- `POST_NOTIFICATIONS` — for Android 13+ compatibility.

## Notes

- Disable battery optimization for this app for the most reliable background delivery.
- The bot must be able to message the target chat (start the bot with `/start` in your personal chat first).
- To post into a Telegram channel, add the bot as a channel admin and use the channel's chat ID (e.g. `-100...`) instead of a personal chat ID.
- Keep your bot token private. If it was exposed, rotate it via @BotFather.

## Project files

```
android/
  app/src/main/java/com/smsrelay/payment/
    MainActivity.java    # UI, settings, permissions, test button
    SmsReceiver.java     # SMS broadcast receiver
    SmsParser.java       # Parses TrxID/amount/provider from SMS text
    TelegramSender.java  # Sends message to Telegram Bot API
    Config.java          # Saved settings (token/chat/channel/enabled)
    LogStore.java        # Local activity log
  app/src/main/res/     # Layout and resources
  app/src/main/AndroidManifest.xml
```
