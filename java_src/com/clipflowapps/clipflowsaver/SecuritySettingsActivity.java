package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SecuritySettingsActivity extends Activity {
    private static final int PENDING_NONE = 0;
    private static final int PENDING_ENABLE_LOCK = 1;
    private static final int PENDING_DISABLE_LOCK = 2;
    private static final int PENDING_TEST = 3;

    private PillToggle tgAppLock;
    private PillToggle tgCredFallback;
    private PillToggle tgFlagSecure;
    private TextView tvAppLockState;
    private TextView tvCredState;
    private TextView tvSecureState;
    private TextView tvTimeoutVal;
    private TextView tvBioStatus;
    private TextView tvLockBadge;

    private int pendingAction = PENDING_NONE;
    private CancellationSignal cancelSig;

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    private class PillToggle extends View {
        private boolean checked = false;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF track = new RectF();

        PillToggle(Context c) {
            super(c);
            setClickable(false);
            setFocusable(false);
        }

        void setChecked(boolean c) {
            if (this.checked != c) {
                this.checked = c;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            setMeasuredDimension(dp(54), dp(30));
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h = getHeight();
            float pad = dp(1);
            track.set(pad, dp(2), w - pad, h - dp(2));
            float rad = track.height() / 2f;

            p.setStyle(Paint.Style.FILL);
            p.setColor(checked ? Color.parseColor("#1E8E4B") : Color.parseColor("#3E4656"));
            cv.drawRoundRect(track, rad, rad, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.2f > 1f ? 1 : 1) + 0.5f);
            p.setColor(checked ? Color.parseColor("#34C769") : Color.parseColor("#737E94"));
            cv.drawRoundRect(track, rad, rad, p);

            float r = (track.height() - dp(7)) / 2f;
            float cx = checked ? (track.right - dp(3.5f > 3f ? 4 : 3) - r) : (track.left + dp(3.5f > 3f ? 4 : 3) + r);
            float cy = track.centerY();

            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            cv.drawCircle(cx, cy, r, p);
        }
    }

    private GradientDrawable cardBg(String hex, int radDp, String strokeHex, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor(hex));
        g.setCornerRadius(dp(radDp));
        if (strokeHex != null && strokeDp > 0) {
            g.setStroke(dp(strokeDp), Color.parseColor(strokeHex));
        }
        return g;
    }

    private LinearLayout makeCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(cardBg("#1A1E26", 14, "#2D3444", 1));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout makeToggleRow(String title, String sub, PillToggle toggle, TextView stateTv, View.OnClickListener clickListener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(6), dp(2), dp(6));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(clickListener);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvT.setTypeface(null, Typeface.BOLD);
        texts.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(sub);
        tvS.setTextColor(Color.parseColor("#9BA4B5"));
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        slp.topMargin = dp(3);
        texts.addView(tvS, slp);

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = dp(12);
        row.addView(texts, tlp);

        LinearLayout swWrap = new LinearLayout(this);
        swWrap.setOrientation(LinearLayout.VERTICAL);
        swWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        swWrap.setClickable(false);
        swWrap.setFocusable(false);
        swWrap.setMinimumWidth(dp(58));
        swWrap.addView(toggle, new LinearLayout.LayoutParams(dp(54), dp(30)));

        stateTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        stateTv.setTypeface(null, Typeface.BOLD);
        stateTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.topMargin = dp(2);
        swWrap.addView(stateTv, stLp);

        row.addView(swWrap, new LinearLayout.LayoutParams(dp(58), ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    private Button makeActionBtn(String text, String fillHex, String strokeHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(cardBg(fillHex, 10, strokeHex, strokeHex != null ? 1 : 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46)
        );
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#111318"));

        // Top Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setBackgroundColor(Color.parseColor("#1A1E26"));
        hdr.setPadding(dp(10), dp(10), dp(14), dp(10));

        Button backBtn = new Button(this);
        backBtn.setText("<");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setBackground(cardBg("#2A303C", 8, null, 0));
        backBtn.setPadding(0, 0, 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(40), dp(40));
        blp.rightMargin = dp(12);
        backBtn.setLayoutParams(blp);
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        hdr.addView(backBtn);

        TextView title = new TextView(this);
        title.setText("Security Settings");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        title.setTypeface(null, Typeface.BOLD);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvLockBadge = new TextView(this);
        tvLockBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tvLockBadge.setTypeface(null, Typeface.BOLD);
        tvLockBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        hdr.addView(tvLockBadge);
        root.addView(hdr);

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(14), dp(14), dp(26));

        // 1. Device Biometric Status Card
        LinearLayout statusCard = makeCard();
        TextView tvStTitle = new TextView(this);
        tvStTitle.setText("Device Security Status");
        tvStTitle.setTextColor(Color.parseColor("#FF9800"));
        tvStTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvStTitle.setTypeface(null, Typeface.BOLD);
        statusCard.addView(tvStTitle);

        tvBioStatus = new TextView(this);
        tvBioStatus.setTextColor(Color.parseColor("#DCE2EC"));
        tvBioStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvBioStatus.setLineSpacing(dp(3), 1.0f);
        LinearLayout.LayoutParams bslp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        bslp.topMargin = dp(6);
        statusCard.addView(tvBioStatus, bslp);
        body.addView(statusCard);

        // 2. Main App Lock Card (Whole row clickable!)
        LinearLayout lockCard = makeCard();
        tgAppLock = new PillToggle(this);
        tvAppLockState = new TextView(this);
        lockCard.addView(makeToggleRow(
            "App Lock (Fingerprint / PIN)",
            "Yahan tap karke MyTube ka lock ON ya OFF karein",
            tgAppLock,
            tvAppLockState,
            new View.OnClickListener() {
                @Override public void onClick(View v) { onAppLockRowTapped(); }
            }
        ));

        View div1 = new View(this);
        div1.setBackgroundColor(Color.parseColor("#2D3444"));
        LinearLayout.LayoutParams dlp1 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dlp1.topMargin = dp(10);
        dlp1.bottomMargin = dp(10);
        lockCard.addView(div1, dlp1);

        tgCredFallback = new PillToggle(this);
        tvCredState = new TextView(this);
        lockCard.addView(makeToggleRow(
            "Phone PIN / Pattern Fallback",
            "Fingerprint na chale to phone lock se kholne ki permission",
            tgCredFallback,
            tvCredState,
            new View.OnClickListener() {
                @Override public void onClick(View v) { onCredRowTapped(); }
            }
        ));
        body.addView(lockCard);

        // 3. Auto-Lock Timer Card
        LinearLayout timerCard = makeCard();
        timerCard.setClickable(true);
        timerCard.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showTimeoutDialog(); }
        });
        LinearLayout tRow = new LinearLayout(this);
        tRow.setOrientation(LinearLayout.HORIZONTAL);
        tRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout tTexts = new LinearLayout(this);
        tTexts.setOrientation(LinearLayout.VERTICAL);
        TextView tvTH = new TextView(this);
        tvTH.setText("Auto-Lock Timing");
        tvTH.setTextColor(Color.WHITE);
        tvTH.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvTH.setTypeface(null, Typeface.BOLD);
        tTexts.addView(tvTH);

        TextView tvTS = new TextView(this);
        tvTS.setText("App background mein jaane ke kitni der baad lock ho");
        tvTS.setTextColor(Color.parseColor("#9BA4B5"));
        tvTS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tTexts.addView(tvTS);
        tRow.addView(tTexts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvTimeoutVal = new TextView(this);
        tvTimeoutVal.setTextColor(Color.parseColor("#FF9800"));
        tvTimeoutVal.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvTimeoutVal.setTypeface(null, Typeface.BOLD);
        tvTimeoutVal.setPadding(dp(8), 0, dp(2), 0);
        tRow.addView(tvTimeoutVal);
        timerCard.addView(tRow);
        body.addView(timerCard);

        // 4. Screen Privacy Card (Whole card clickable!)
        LinearLayout privCard = makeCard();
        tgFlagSecure = new PillToggle(this);
        tvSecureState = new TextView(this);
        privCard.addView(makeToggleRow(
            "Hide Preview & Block Screenshots",
            "Recent Apps mein preview hide aur screenshot block karega",
            tgFlagSecure,
            tvSecureState,
            new View.OnClickListener() {
                @Override public void onClick(View v) { onSecureRowTapped(); }
            }
        ));
        body.addView(privCard);

        // 5. Actions Card
        LinearLayout actCard = makeCard();
        TextView tvActH = new TextView(this);
        tvActH.setText("Quick Security Tools");
        tvActH.setTextColor(Color.WHITE);
        tvActH.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tvActH.setTypeface(null, Typeface.BOLD);
        actCard.addView(tvActH);

        Button btnTest = makeActionBtn("Test Fingerprint / PIN Prompt", "#E67624", null);
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runVerification(PENDING_TEST, "Test Security Prompt", "Apna Fingerprint ya Phone PIN test karein");
            }
        });
        actCard.addView(btnTest);

        Button btnLocker = makeActionBtn("Open Private Locker (AES-256 Vault)", "#262C38", "#3D4659");
        btnLocker.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try { startActivity(new Intent(SecuritySettingsActivity.this, PrivateLockerActivity.class)); }
                catch (Throwable t) { Toast.makeText(SecuritySettingsActivity.this, "Private Locker error", Toast.LENGTH_SHORT).show(); }
            }
        });
        actCard.addView(btnLocker);

        Button btnSys = makeActionBtn("Open Phone Biometric Settings", "#262C38", "#3D4659");
        btnSys.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AppLockManager.openBiometricSettings(SecuritySettingsActivity.this);
            }
        });
        actCard.addView(btnSys);
        body.addView(actCard);

        // 6. Honest Face Unlock Note Card
        LinearLayout noteCard = makeCard();
        TextView tvNote = new TextView(this);
        tvNote.setText(
            "Face Unlock jaankari: Redmi/HyperOS ka 2D Face Unlock generally sirf system apps mein kaam karta hai "
            + "aur 3rd-party app prompts mein hide rehta hai. Agar aapko Face Unlock se MyTube kholna hai, "
            + "to phone ki Settings -> Apps -> App lock mein MyTube ko lock kar sakte hain."
        );
        tvNote.setTextColor(Color.parseColor("#9BA4B5"));
        tvNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvNote.setLineSpacing(dp(3), 1.0f);
        noteCard.addView(tvNote);
        body.addView(noteCard);

        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ));
        setContentView(root);

        refreshUiState();
    }

    private void applyToggleVisual(PillToggle tg, TextView tv, boolean on) {
        tg.setChecked(on);
        tv.setText(on ? "ON" : "OFF");
        tv.setTextColor(on ? Color.parseColor("#34C769") : Color.parseColor("#9BA4B5"));
    }

    private void refreshUiState() {
        boolean en = AppLockManager.isEnabled(this);
        applyToggleVisual(tgAppLock, tvAppLockState, en);
        applyToggleVisual(tgCredFallback, tvCredState, AppLockManager.isAllowDeviceCred(this));
        applyToggleVisual(tgFlagSecure, tvSecureState, AppLockManager.isFlagSecure(this));

        tvTimeoutVal.setText(AppLockManager.getTimeoutLabel(AppLockManager.getTimeoutSeconds(this)) + "  >");
        tvLockBadge.setText(en ? "LOCK ON" : "LOCK OFF");
        tvLockBadge.setTextColor(Color.WHITE);
        tvLockBadge.setBackground(cardBg(en ? "#1E8E4B" : "#444C5E", 12, null, 0));

        int bio = AppLockManager.getBiometricStatus(this);
        String bioTxt;
        if (bio == AppLockManager.BIO_READY) bioTxt = "Ready (Enrolled)";
        else if (bio == AppLockManager.BIO_NONE_ENROLLED) bioTxt = "Enrolled nahi hai";
        else if (bio == AppLockManager.BIO_NO_HW) bioTxt = "Hardware unavailable";
        else bioTxt = "Check unavailable";

        String fp = AppLockManager.hasFingerprintHardware(this) ? "Supported" : "Not detected";
        String face = AppLockManager.hasFaceHardware(this) ? "System App Lock only (HyperOS)" : "OS / Hardware dependent";
        String pin = AppLockManager.isDeviceSecure(this) ? "Active" : "Set nahi hai";

        tvBioStatus.setText(
            "• Biometric Status: " + bioTxt
            + "\n• Fingerprint Sensor: " + fp
            + "\n• Face Unlock: " + face
            + "\n• Phone PIN / Pattern: " + pin
        );
    }

    private void onAppLockRowTapped() {
        boolean currentlyEnabled = AppLockManager.isEnabled(this);
        if (!currentlyEnabled) {
            if (!AppLockManager.canAuthenticateAny(this)) {
                new AlertDialog.Builder(this)
                    .setTitle("Phone Lock Set Nahi Hai")
                    .setMessage("App Lock ON karne ke liye pehle phone ki Settings mein Fingerprint ya PIN/Pattern set karein.")
                    .setPositiveButton("Open Settings", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            AppLockManager.openBiometricSettings(SecuritySettingsActivity.this);
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
                return;
            }
            runVerification(PENDING_ENABLE_LOCK, "Enable MyTube App Lock", "Lock ON karne ke liye verify karein");
        } else {
            runVerification(PENDING_DISABLE_LOCK, "Disable MyTube App Lock", "Lock OFF karne ke liye verify karein");
        }
    }

    private void onCredRowTapped() {
        boolean next = !AppLockManager.isAllowDeviceCred(this);
        if (!next && AppLockManager.getBiometricStatus(this) != AppLockManager.BIO_READY) {
            Toast.makeText(this, "Pehle Fingerprint enroll karein!", Toast.LENGTH_SHORT).show();
            return;
        }
        AppLockManager.setAllowDeviceCred(this, next);
        refreshUiState();
        Toast.makeText(this, next ? "Phone PIN fallback ON" : "Sirf Biometric mode ON", Toast.LENGTH_SHORT).show();
    }

    private void onSecureRowTapped() {
        boolean next = !AppLockManager.isFlagSecure(this);
        AppLockManager.setFlagSecure(this, next);
        AppLockManager.applySecureWindowFlag(this);
        refreshUiState();
        Toast.makeText(this, next ? "Screen preview hide & screenshot block ON" : "Screen privacy OFF", Toast.LENGTH_SHORT).show();
    }

    private void showTimeoutDialog() {
        final int[] secs = {0, 30, 60, 300, -1};
        final String[] labels = {
            "Immediately (har baar background se lautne par)",
            "After 30 seconds",
            "After 1 minute (Recommended)",
            "After 5 minutes",
            "Only on fresh app open"
        };
        int cur = AppLockManager.getTimeoutSeconds(this);
        int checked = 2;
        for (int i = 0; i < secs.length; i++) {
            if (secs[i] == cur) { checked = i; break; }
        }
        new AlertDialog.Builder(this)
            .setTitle("Auto-Lock Timing Chuno")
            .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    AppLockManager.setTimeoutSeconds(SecuritySettingsActivity.this, secs[which]);
                    dialog.dismiss();
                    refreshUiState();
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void runVerification(final int action, String title, String subtitle) {
        cancelActivePrompt();
        pendingAction = action;
        boolean allowCred = AppLockManager.isAllowDeviceCred(this)
            || (AppLockManager.getBiometricStatus(this) != AppLockManager.BIO_READY);
        cancelSig = AppLockManager.authenticate(
            this, title, subtitle, "Cancel", allowCred,
            new AppLockManager.AuthListener() {
                @Override public void onSuccess() { completePendingAction(true, null); }
                @Override public void onFailedAttempt() {}
                @Override public void onError(int code, String message) { completePendingAction(false, message); }
                @Override public void onRequestLegacyDeviceCred() {
                    boolean ok = AppLockManager.launchDeviceCredential(
                        SecuritySettingsActivity.this,
                        "MyTube Security",
                        "Apna phone PIN, Pattern ya Password daalein"
                    );
                    if (!ok) completePendingAction(false, "Phone screen lock set nahi hai");
                }
            }
        );
    }

    private void completePendingAction(boolean ok, String errMsg) {
        int act = pendingAction;
        pendingAction = PENDING_NONE;
        cancelSig = null;
        if (!ok) {
            if (errMsg != null && !errMsg.isEmpty()) {
                Toast.makeText(this, errMsg, Toast.LENGTH_SHORT).show();
            }
            refreshUiState();
            return;
        }
        if (act == PENDING_ENABLE_LOCK) {
            AppLockManager.setEnabled(this, true);
            Toast.makeText(this, "MyTube App Lock ON ho gaya!", Toast.LENGTH_SHORT).show();
        } else if (act == PENDING_DISABLE_LOCK) {
            AppLockManager.setEnabled(this, false);
            Toast.makeText(this, "MyTube App Lock OFF ho gaya!", Toast.LENGTH_SHORT).show();
        } else if (act == PENDING_TEST) {
            Toast.makeText(this, "Verification successful! Biometric kaam kar raha hai.", Toast.LENGTH_SHORT).show();
        }
        refreshUiState();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppLockManager.REQ_DEVICE_CRED) {
            completePendingAction(resultCode == RESULT_OK, resultCode == RESULT_OK ? null : "Verification cancel ho gaya");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUiState();
    }

    private void cancelActivePrompt() {
        try {
            if (cancelSig != null && !cancelSig.isCanceled()) cancelSig.cancel();
        } catch (Throwable ignored) {}
        cancelSig = null;
    }

    @Override
    protected void onDestroy() {
        cancelActivePrompt();
        super.onDestroy();
    }
}
