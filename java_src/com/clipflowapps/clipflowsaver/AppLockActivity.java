package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class AppLockActivity extends Activity {
    private TextView tvStatus;
    private Button btnUnlock;
    private Button btnPinFallback;
    private CancellationSignal cancelSig;
    private boolean authInFlight = false;
    private boolean autoPromptAttempted = false;
    private boolean unlockedDone = false;

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    private GradientDrawable roundBg(String hex, int radDp, String strokeHex, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor(hex));
        g.setCornerRadius(dp(radDp));
        if (strokeHex != null && strokeDp > 0) {
            g.setStroke(dp(strokeDp), Color.parseColor(strokeHex));
        }
        return g;
    }

    private class PadlockIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        PadlockIconView(Context c) { super(c); }
        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float u = dp(1);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(Color.parseColor("#FF8A2B"));
            p.setStrokeWidth(3.2f * u);
            RectF arch = new RectF(cx - 10 * u, cy - 20 * u, cx + 10 * u, cy);
            cv.drawArc(arch, 180, 180, false, p);
            cv.drawLine(cx - 10 * u, cy - 10 * u, cx - 10 * u, cy - 2 * u, p);
            cv.drawLine(cx + 10 * u, cy - 10 * u, cx + 10 * u, cy - 2 * u, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawRoundRect(new RectF(cx - 15 * u, cy - 4 * u, cx + 15 * u, cy + 19 * u), 5 * u, 5 * u, p);
            p.setColor(Color.parseColor("#111318"));
            cv.drawCircle(cx, cy + 6 * u, 3.2f * u, p);
            cv.drawRoundRect(new RectF(cx - 1.6f * u, cy + 7 * u, cx + 1.6f * u, cy + 14 * u), u, u, p);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        AppLockManager.applySecureWindowFlag(this);
        try {
            Window w = getWindow();
            if (w != null && Build.VERSION.SDK_INT >= 21) {
                w.setStatusBarColor(Color.parseColor("#111318"));
                w.setNavigationBarColor(Color.parseColor("#111318"));
            }
        } catch (Throwable ignored) {}

        if (!AppLockManager.isEnabled(this) || !AppLockManager.isLocked()) {
            finishNoAnim();
            return;
        }

        if (!AppLockManager.canAuthenticateAny(this)) {
            Toast.makeText(this, "Phone lock hataya hua mila — MyTube unlock kiya gaya.", Toast.LENGTH_LONG).show();
            completeUnlock();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.parseColor("#111318"));
        root.setPadding(dp(28), dp(28), dp(28), dp(28));

        LinearLayout iconBadge = new LinearLayout(this);
        iconBadge.setGravity(Gravity.CENTER);
        iconBadge.setBackground(roundBg("#1E1A16", 44, "#E67624", 2));
        iconBadge.addView(new PadlockIconView(this), new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(88), dp(88));
        ibLp.bottomMargin = dp(22);
        root.addView(iconBadge, ibLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("MyTube Locked");
        tvTitle.setTextColor(Color.WHITE);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        root.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Fingerprint ya Phone Lock se app kholein");
        tvSub.setTextColor(Color.parseColor("#A0A8B8"));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(8);
        subLp.bottomMargin = dp(26);
        root.addView(tvSub, subLp);

        tvStatus = new TextView(this);
        tvStatus.setText("Unlock karne ke liye verify karein");
        tvStatus.setTextColor(Color.parseColor("#D6DCE6"));
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.bottomMargin = dp(20);
        root.addView(tvStatus, stLp);

        btnUnlock = new Button(this);
        btnUnlock.setText("Fingerprint se Unlock Karein");
        btnUnlock.setAllCaps(false);
        btnUnlock.setTextColor(Color.WHITE);
        btnUnlock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btnUnlock.setTypeface(null, Typeface.BOLD);
        btnUnlock.setBackground(roundBg("#E67624", 12, null, 0));
        btnUnlock.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startAuthPrompt();
            }
        });
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        );
        uLp.bottomMargin = dp(12);
        root.addView(btnUnlock, uLp);

        btnPinFallback = new Button(this);
        btnPinFallback.setText("Phone PIN / Pattern Use Karein");
        btnPinFallback.setAllCaps(false);
        btnPinFallback.setTextColor(Color.parseColor("#EAEAEA"));
        btnPinFallback.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        btnPinFallback.setBackground(roundBg("#232833", 12, "#3E4656", 1));
        boolean showFallback = AppLockManager.isDeviceSecure(this)
            && (AppLockManager.isAllowDeviceCred(this) || AppLockManager.getBiometricStatus(this) != AppLockManager.BIO_READY);
        btnPinFallback.setVisibility(showFallback ? View.VISIBLE : View.GONE);
        btnPinFallback.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelPrompt();
                AppLockManager.launchDeviceCredential(
                    AppLockActivity.this,
                    "Unlock MyTube",
                    "Apna phone PIN, Pattern ya Password daalein"
                );
            }
        });
        root.addView(btnPinFallback, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)
        ));

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLockManager.applySecureWindowFlag(this);
        if (unlockedDone || !AppLockManager.isEnabled(this) || !AppLockManager.isLocked()) {
            finishNoAnim();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && !unlockedDone && AppLockManager.isLocked()
            && !authInFlight && !autoPromptAttempted && !AppLockManager.isDeviceCredInFlight()) {
            autoPromptAttempted = true;
            startAuthPrompt();
        }
    }

    private void cancelPrompt() {
        try {
            if (cancelSig != null && !cancelSig.isCanceled()) {
                cancelSig.cancel();
            }
        } catch (Throwable ignored) {}
        cancelSig = null;
        authInFlight = false;
    }

    private void completeUnlock() {
        if (unlockedDone) return;
        unlockedDone = true;
        authInFlight = false;
        cancelSig = null;
        AppLockManager.markUnlocked();
        finishNoAnim();
    }

    private void startAuthPrompt() {
        if (isFinishing() || unlockedDone) return;
        if (!AppLockManager.canAuthenticateAny(this)) {
            completeUnlock();
            return;
        }
        cancelPrompt();
        authInFlight = true;
        if (tvStatus != null) tvStatus.setText("Verification chal raha hai...");
        boolean allowCred = AppLockManager.isAllowDeviceCred(this)
            || (AppLockManager.getBiometricStatus(this) != AppLockManager.BIO_READY);

        cancelSig = AppLockManager.authenticate(
            this,
            "Unlock MyTube",
            "Fingerprint ya Phone Lock se verify karein",
            "Cancel",
            allowCred,
            new AppLockManager.AuthListener() {
                @Override
                public void onSuccess() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            completeUnlock();
                        }
                    });
                }

                @Override
                public void onFailedAttempt() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (tvStatus != null) tvStatus.setText("Match nahi hua — dobara try karein");
                        }
                    });
                }

                @Override
                public void onError(int code, final String message) {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            authInFlight = false;
                            cancelSig = null;
                            if (tvStatus != null) {
                                tvStatus.setText(message != null ? message : "Unlock cancel ho gaya");
                            }
                        }
                    });
                }

                @Override
                public void onRequestLegacyDeviceCred() {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            authInFlight = false;
                            cancelSig = null;
                            boolean ok = AppLockManager.launchDeviceCredential(
                                AppLockActivity.this,
                                "Unlock MyTube",
                                "Apna phone PIN, Pattern ya Password daalein"
                            );
                            if (!ok && tvStatus != null) {
                                tvStatus.setText("Phone screen lock available nahi hai");
                            }
                        }
                    });
                }
            }
        );
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppLockManager.REQ_DEVICE_CRED) {
            AppLockManager.setDeviceCredInFlight(false);
            if (resultCode == RESULT_OK) {
                completeUnlock();
            } else if (tvStatus != null) {
                tvStatus.setText("PIN verification cancel ho gaya");
            }
        }
    }

    @Override
    public void onBackPressed() {
        try {
            moveTaskToBack(true);
        } catch (Throwable ignored) {}
    }

    private void finishNoAnim() {
        cancelPrompt();
        finish();
        try { overridePendingTransition(0, 0); } catch (Throwable ignored) {}
    }

    @Override
    protected void onDestroy() {
        AppLockManager.setDeviceCredInFlight(false);
        cancelPrompt();
        super.onDestroy();
    }
}
