package com.smsrelay.payment;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.graphics.BitmapFactory;
import java.io.InputStream;

public class SplashActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(buildUi());

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isFinishing()) return;
            startActivity(new Intent(SplashActivity.this, MainActivity.class));
            finish();
        }, 1400);
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0A4D41"));
        root.setGravity(Gravity.CENTER);
        int pad = dp(32);
        root.setPadding(pad, pad, pad, pad);

        // Circle container
        FrameLayout circleFrame = new FrameLayout(this);
        LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(dp(220), dp(220));
        frameLp.gravity = Gravity.CENTER_HORIZONTAL;
        circleFrame.setLayoutParams(frameLp);

        View circleBg = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#0F6A5A"));
        bg.setStroke(dp(3), Color.parseColor("#D6EAE5"));
        circleBg.setBackground(bg);
        circleFrame.addView(circleBg, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        ImageView logo = new ImageView(this);
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(dp(170), dp(170));
        logoLp.gravity = Gravity.CENTER;
        logo.setLayoutParams(logoLp);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("App logo");
        loadAssetImage(logo, "logo_circle.png");
        circleFrame.addView(logo);

        root.addView(circleFrame);

        TextView title = new TextView(this);
        title.setText("SMS Payment Relay");
        title.setTextColor(Color.parseColor("#F4FAF8"));
        title.setTextSize(28);
        title.setTypeface(Typeface.SERIF, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(28);
        title.setLayoutParams(titleLp);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Automatic payment SMS to Telegram");
        sub.setTextColor(Color.parseColor("#B9D6CF"));
        sub.setTextSize(14);
        sub.setTypeface(Typeface.SERIF);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(8);
        sub.setLayoutParams(subLp);
        root.addView(sub);

        ProgressBar pb = new ProgressBar(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        pbLp.topMargin = dp(36);
        pbLp.gravity = Gravity.CENTER_HORIZONTAL;
        pb.setLayoutParams(pbLp);
        root.addView(pb);

        TextView loading = new TextView(this);
        loading.setText("Loading...");
        loading.setTextColor(Color.parseColor("#D6EAE5"));
        loading.setTextSize(13);
        loading.setTypeface(Typeface.SERIF);
        loading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lLp.topMargin = dp(12);
        loading.setLayoutParams(lLp);
        root.addView(loading);

        return root;
    }

    private void loadAssetImage(ImageView view, String name) {
        try {
            InputStream is = getAssets().open(name);
            view.setImageBitmap(BitmapFactory.decodeStream(is));
            is.close();
        } catch (Exception ignored) {
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
