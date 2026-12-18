package com.rustpay.bd;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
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
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0B5345"));
        try {
            InputStream is = getAssets().open("bc.png");
            BitmapDrawable bd = new BitmapDrawable(getResources(), BitmapFactory.decodeStream(is));
            root.setBackground(bd);
            is.close();
        } catch (Exception ignored) {}

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int pad = dp(32);
        content.setPadding(pad, pad, pad, pad);
        root.addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // circle logo
        FrameLayout circleFrame = new FrameLayout(this);
        LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(dp(220), dp(220));
        frameLp.gravity = Gravity.CENTER_HORIZONTAL;
        circleFrame.setLayoutParams(frameLp);

        View circleBg = new View(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.parseColor("#330B5345"));
        bg.setStroke(dp(2), Color.parseColor("#88FFFFFF"));
        circleBg.setBackground(bg);
        circleFrame.addView(circleBg, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        ImageView logo = new ImageView(this);
        FrameLayout.LayoutParams logoLp = new FrameLayout.LayoutParams(dp(170), dp(170));
        logoLp.gravity = Gravity.CENTER;
        logo.setLayoutParams(logoLp);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        loadAssetImage(logo, "logo_circle.png");
        circleFrame.addView(logo);
        content.addView(circleFrame);

        Typeface tf = getTemplateFont();

        TextView title = new TextView(this);
        title.setText("𝐑𝐮𝐬𝐭 𝐏𝐚𝐲");
        title.setTextColor(Color.WHITE);
        title.setTextSize(30);
        title.setTypeface(tf);
        title.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-2, -2);
        titleLp.topMargin = dp(28);
        title.setLayoutParams(titleLp);
        content.addView(title);

        TextView sub = new TextView(this);
        sub.setText("@rustpaybd");
        sub.setTextColor(Color.parseColor("#D6FFF5"));
        sub.setTextSize(15);
        sub.setTypeface(tf);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-2, -2);
        subLp.topMargin = dp(8);
        sub.setLayoutParams(subLp);
        content.addView(sub);

        ProgressBar pb = new ProgressBar(this);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        pbLp.topMargin = dp(36);
        pbLp.gravity = Gravity.CENTER_HORIZONTAL;
        pb.setLayoutParams(pbLp);
        content.addView(pb);

        TextView loading = new TextView(this);
        loading.setText("Loading...");
        loading.setTextColor(Color.parseColor("#E8FFFFFF"));
        loading.setTextSize(13);
        loading.setTypeface(tf);
        loading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(-2, -2);
        lLp.topMargin = dp(12);
        loading.setLayoutParams(lLp);
        content.addView(loading);

        return root;
    }

    private Typeface getTemplateFont() {
        try {
            return Typeface.createFromAsset(getAssets(), "fonts/LibreBaskerville-BoldItalic.ttf");
        } catch (Exception e) {
            return Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC);
        }
    }

    private void loadAssetImage(ImageView view, String name) {
        try {
            InputStream is = getAssets().open(name);
            view.setImageBitmap(BitmapFactory.decodeStream(is));
            is.close();
        } catch (Exception ignored) {}
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
