package com.clipflowapps.clipflowsaver;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class SecuritySettingsActivity extends Activity {
    private static final int PENDING_NONE = 0;
    private static final int PENDING_ENABLE_SYSTEM = 1;
    private static final int PENDING_TEST_SYSTEM = 2;
    private static final int PENDING_CUSTOM_CB = 3;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());

    private PillToggle tgAppLock;
    private PillToggle tgCredFallback;
    private PillToggle tgFlagSecure;
    private TextView tvAppLockState;
    private TextView tvCredState;
    private TextView tvSecureState;
    private TextView tvTimeoutVal;
    private TextView tvBioStatus;
    private TextView tvLockBadge;

    private LinearLayout rowPersonalMode;
    private LinearLayout rowSystemMode;
    private TextView tvPersonalSub;
    private TextView tvPersonalBadge;
    private TextView tvSystemSub;
    private TextView tvSystemBadge;
    private View divCredRow;
    private LinearLayout credRowWrap;

    private int pendingAction = PENDING_NONE;
    private Runnable pendingCustomSuccess = null;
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
            p.setStrokeWidth(dp(1) + 0.5f);
            p.setColor(checked ? Color.parseColor("#34C769") : Color.parseColor("#737E94"));
            cv.drawRoundRect(track, rad, rad, p);

            float r = (track.height() - dp(7)) / 2f;
            float cx = checked ? (track.right - dp(4) - r) : (track.left + dp(4) + r);
            float cy = track.centerY();

            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.WHITE);
            cv.drawCircle(cx, cy, r, p);
        }
    }

    private GradientDrawable cardBg(String hex, int radDp, String strokeHex, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor(ThemeSyncManager.mapSurfaceHex(this, hex)));
        g.setCornerRadius(dp(radDp));
        if (strokeHex != null && strokeDp > 0) {
            g.setStroke(dp(strokeDp), Color.parseColor(ThemeSyncManager.mapStrokeHex(this, strokeHex)));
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

    private Button makeSmallChipBtn(String text, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setTypeface(null, Typeface.BOLD);
        b.setBackground(cardBg("#262C38", 10, "#434E63", 1));
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setOnClickListener(listener);
        return b;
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
                ThemeSyncManager.syncSystemBars(this);
            }
        } catch (Throwable ignored) {}

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(ThemeSyncManager.bgColor(this));

        // Top Header
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setBackgroundColor(ThemeSyncManager.headerColor(this));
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

        // 1. Status Card
        LinearLayout statusCard = makeCard();
        TextView tvStTitle = new TextView(this);
        tvStTitle.setText("Active Security Status");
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

        // 2. Master App Lock Toggle Card
        LinearLayout masterCard = makeCard();
        tgAppLock = new PillToggle(this);
        tvAppLockState = new TextView(this);
        masterCard.addView(makeToggleRow(
            "App Lock",
            "Yahan se MyTube ka lock ON ya OFF karein",
            tgAppLock,
            tvAppLockState,
            new View.OnClickListener() {
                @Override public void onClick(View v) { onMasterToggleTapped(); }
            }
        ));
        body.addView(masterCard);

        // 3. Two Lock Mode Settings Card
        LinearLayout modesCard = makeCard();
        TextView tvModeHdr = new TextView(this);
        tvModeHdr.setText("Lock Type Chuno (Unlock par sirf wahi dikhega)");
        tvModeHdr.setTextColor(Color.parseColor("#FF9800"));
        tvModeHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tvModeHdr.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams mhLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        mhLp.bottomMargin = dp(10);
        modesCard.addView(tvModeHdr, mhLp);

        // Option A: Personal Security Lock
        rowPersonalMode = new LinearLayout(this);
        rowPersonalMode.setOrientation(LinearLayout.VERTICAL);
        rowPersonalMode.setPadding(dp(12), dp(12), dp(12), dp(12));
        rowPersonalMode.setClickable(true);
        rowPersonalMode.setFocusable(true);
        rowPersonalMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onPersonalModeTapped(); }
        });

        LinearLayout pTop = new LinearLayout(this);
        pTop.setOrientation(LinearLayout.HORIZONTAL);
        pTop.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout pTxts = new LinearLayout(this);
        pTxts.setOrientation(LinearLayout.VERTICAL);
        TextView tvPT = new TextView(this);
        tvPT.setText("1. Personal Security Lock");
        tvPT.setTextColor(Color.WHITE);
        tvPT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvPT.setTypeface(null, Typeface.BOLD);
        pTxts.addView(tvPT);

        tvPersonalSub = new TextView(this);
        tvPersonalSub.setTextColor(Color.parseColor("#A0A8B8"));
        tvPersonalSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        LinearLayout.LayoutParams pslp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pslp.topMargin = dp(3);
        pTxts.addView(tvPersonalSub, pslp);
        pTop.addView(pTxts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvPersonalBadge = new TextView(this);
        tvPersonalBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvPersonalBadge.setTypeface(null, Typeface.BOLD);
        tvPersonalBadge.setPadding(dp(9), dp(4), dp(9), dp(4));
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pbLp.leftMargin = dp(8);
        pTop.addView(tvPersonalBadge, pbLp);
        rowPersonalMode.addView(pTop);

        LinearLayout pBtns = new LinearLayout(this);
        pBtns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams pbsLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        pbsLp.topMargin = dp(10);

        Button btnSetPin = makeSmallChipBtn("6-Digit PIN", new View.OnClickListener() {
            @Override public void onClick(View v) { requestPersonalSetup(AppLockManager.PERSONAL_PIN, true); }
        });
        Button btnSetPwd = makeSmallChipBtn("Password", new View.OnClickListener() {
            @Override public void onClick(View v) { requestPersonalSetup(AppLockManager.PERSONAL_PASSWORD, true); }
        });
        Button btnSetPat = makeSmallChipBtn("Pattern", new View.OnClickListener() {
            @Override public void onClick(View v) { requestPersonalSetup(AppLockManager.PERSONAL_PATTERN, true); }
        });
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        c1.rightMargin = dp(6);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        c2.rightMargin = dp(6);
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(0, dp(36), 1f);
        pBtns.addView(btnSetPin, c1);
        pBtns.addView(btnSetPwd, c2);
        pBtns.addView(btnSetPat, c3);
        rowPersonalMode.addView(pBtns, pbsLp);
        modesCard.addView(rowPersonalMode);

        View spacer = new View(this);
        modesCard.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10)));

        // Option B: System Lock
        rowSystemMode = new LinearLayout(this);
        rowSystemMode.setOrientation(LinearLayout.HORIZONTAL);
        rowSystemMode.setGravity(Gravity.CENTER_VERTICAL);
        rowSystemMode.setPadding(dp(12), dp(12), dp(12), dp(12));
        rowSystemMode.setClickable(true);
        rowSystemMode.setFocusable(true);
        rowSystemMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onSystemModeTapped(); }
        });

        LinearLayout sTxts = new LinearLayout(this);
        sTxts.setOrientation(LinearLayout.VERTICAL);
        TextView tvST = new TextView(this);
        tvST.setText("2. System Lock");
        tvST.setTextColor(Color.WHITE);
        tvST.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvST.setTypeface(null, Typeface.BOLD);
        sTxts.addView(tvST);

        tvSystemSub = new TextView(this);
        tvSystemSub.setTextColor(Color.parseColor("#A0A8B8"));
        tvSystemSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.2f);
        LinearLayout.LayoutParams sslp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sslp.topMargin = dp(3);
        sTxts.addView(tvSystemSub, sslp);
        rowSystemMode.addView(sTxts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvSystemBadge = new TextView(this);
        tvSystemBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tvSystemBadge.setTypeface(null, Typeface.BOLD);
        tvSystemBadge.setPadding(dp(9), dp(4), dp(9), dp(4));
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        sbLp.leftMargin = dp(8);
        rowSystemMode.addView(tvSystemBadge, sbLp);
        modesCard.addView(rowSystemMode);

        divCredRow = new View(this);
        divCredRow.setBackgroundColor(ThemeSyncManager.cardBorderColor(this));
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        dLp.topMargin = dp(12);
        dLp.bottomMargin = dp(8);
        modesCard.addView(divCredRow, dLp);

        tgCredFallback = new PillToggle(this);
        tvCredState = new TextView(this);
        credRowWrap = makeToggleRow(
            "System PIN / Pattern Fallback",
            "Sirf System Lock ke liye: Fingerprint na chale to phone lock allow",
            tgCredFallback,
            tvCredState,
            new View.OnClickListener() {
                @Override public void onClick(View v) { onCredRowTapped(); }
            }
        );
        modesCard.addView(credRowWrap);
        body.addView(modesCard);

        // 4. Auto-Lock Timer Card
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

        // 5. Screen Privacy Card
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

        // 6. Quick Tools Card
        LinearLayout actCard = makeCard();
        TextView tvActH = new TextView(this);
        tvActH.setText("Quick Security Tools");
        tvActH.setTextColor(Color.WHITE);
        tvActH.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tvActH.setTypeface(null, Typeface.BOLD);
        actCard.addView(tvActH);

        Button btnTest = makeActionBtn("Test Active Lock", "#E67624", null);
        btnTest.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onTestActiveLock(); }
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
        MyTubeLogger.installUncaughtHandler(this);
        Button btnDiag = makeActionBtn("Diagnostics & P95 Latency Logs", "#262C38", "#3D4659");
        btnDiag.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { MyTubeLogger.showDiagnosticsDialog(SecuritySettingsActivity.this); }
        });
        actCard.addView(btnDiag);
        body.addView(actCard);

        // 7. Short Note Card
        LinearLayout noteCard = makeCard();
        TextView tvNote = new TextView(this);
        tvNote.setText(
            "Note: App kholte waqt sirf active lock dikhega. Personal Security Lock active ho to phone ka "
            + "Fingerprint/PIN prompt nahi aayega; System Lock active ho to personal lock nahi aayega. "
            + "HyperOS par 2D Face Unlock sirf phone ke system App Lock mein chalta hai."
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
        ThemeSyncManager.rethemeTextTree(root, this);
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
        int mode = AppLockManager.getLockMode(this);
        int pType = AppLockManager.getPersonalType(this);
        boolean hasPersonal = AppLockManager.hasPersonalCredential(this);

        applyToggleVisual(tgAppLock, tvAppLockState, en);
        applyToggleVisual(tgCredFallback, tvCredState, AppLockManager.isAllowDeviceCred(this));
        applyToggleVisual(tgFlagSecure, tvSecureState, AppLockManager.isFlagSecure(this));

        tvTimeoutVal.setText(AppLockManager.getTimeoutLabel(AppLockManager.getTimeoutSeconds(this)) + "  >");
        tvLockBadge.setText(en ? "LOCK ON" : "LOCK OFF");
        tvLockBadge.setTextColor(Color.WHITE);
        tvLockBadge.setBackground(cardBg(en ? "#1E8E4B" : "#444C5E", 12, null, 0));

        boolean pSelected = (mode == AppLockManager.MODE_PERSONAL);
        rowPersonalMode.setBackground(cardBg(
            pSelected ? "#1D2A24" : "#141820", 12,
            pSelected ? "#34C769" : "#2D3444", pSelected ? 2 : 1
        ));
        tvPersonalSub.setText(hasPersonal
            ? ("Saved: " + AppLockManager.getPersonalTypeLabel(pType) + " • Sirf Personal Lock dikhega")
            : "6-Digit PIN, Password ya Pattern set karein");
        tvPersonalBadge.setText((pSelected && en) ? "ACTIVE" : (pSelected ? "SELECTED" : "USE"));
        tvPersonalBadge.setTextColor(Color.WHITE);
        tvPersonalBadge.setBackground(cardBg(
            (pSelected && en) ? "#1E8E4B" : (pSelected ? "#E67624" : "#3A4254"), 10, null, 0
        ));

        boolean sSelected = (mode == AppLockManager.MODE_SYSTEM);
        rowSystemMode.setBackground(cardBg(
            sSelected ? "#1D2A24" : "#141820", 12,
            sSelected ? "#34C769" : "#2D3444", sSelected ? 2 : 1
        ));
        tvSystemSub.setText("Sirf phone Fingerprint / Screen Lock dikhega");
        tvSystemBadge.setText((sSelected && en) ? "ACTIVE" : (sSelected ? "SELECTED" : "USE"));
        tvSystemBadge.setTextColor(Color.WHITE);
        tvSystemBadge.setBackground(cardBg(
            (sSelected && en) ? "#1E8E4B" : (sSelected ? "#E67624" : "#3A4254"), 10, null, 0
        ));

        divCredRow.setVisibility(sSelected ? View.VISIBLE : View.GONE);
        credRowWrap.setVisibility(sSelected ? View.VISIBLE : View.GONE);

        String activeTxt;
        if (!en) {
            activeTxt = "OFF";
        } else if (pSelected) {
            activeTxt = "Personal (" + AppLockManager.getPersonalTypeLabel(pType) + ")";
        } else {
            activeTxt = "System Lock";
        }
        String personalSavedTxt = hasPersonal ? AppLockManager.getPersonalTypeLabel(pType) : "Not set";
        String fp = AppLockManager.hasFingerprintHardware(this) ? "Supported" : "Not detected";
        String pin = AppLockManager.isDeviceSecure(this) ? "Active" : "Set nahi hai";

        tvBioStatus.setText(
            "• Active App Lock: " + activeTxt
            + "\n• Personal Lock Saved: " + personalSavedTxt
            + "\n• Fingerprint Sensor: " + fp
            + "\n• Phone PIN / Pattern: " + pin
        );
    }

    private void runCurrentLockVerification(String title, String subtitle, final Runnable onVerified) {
        if (!AppLockManager.isEnabled(this)) {
            if (onVerified != null) onVerified.run();
            return;
        }
        if (AppLockManager.getLockMode(this) == AppLockManager.MODE_PERSONAL) {
            if (!AppLockManager.hasPersonalCredential(this)) {
                if (onVerified != null) onVerified.run();
                return;
            }
            showPersonalVerifyDialog(title, subtitle, onVerified);
        } else {
            if (!AppLockManager.canAuthenticateSystem(this)) {
                if (onVerified != null) onVerified.run();
                return;
            }
            pendingCustomSuccess = onVerified;
            runSystemVerification(PENDING_CUSTOM_CB, title, subtitle);
        }
    }

    private void onMasterToggleTapped() {
        if (AppLockManager.isEnabled(this)) {
            runCurrentLockVerification("Disable App Lock", "Lock OFF karne ke liye current lock verify karein", new Runnable() {
                @Override
                public void run() {
                    AppLockManager.setEnabled(SecuritySettingsActivity.this, false);
                    Toast.makeText(SecuritySettingsActivity.this, "MyTube App Lock OFF ho gaya!", Toast.LENGTH_SHORT).show();
                    refreshUiState();
                }
            });
            return;
        }

        if (AppLockManager.getLockMode(this) == AppLockManager.MODE_PERSONAL) {
            if (!AppLockManager.hasPersonalCredential(this)) {
                showPersonalTypeChooser(true);
            } else {
                showPersonalVerifyDialog("Enable Personal Lock", "Lock ON karne ke liye apna Personal Lock verify karein", new Runnable() {
                    @Override
                    public void run() {
                        AppLockManager.setEnabled(SecuritySettingsActivity.this, true);
                        Toast.makeText(SecuritySettingsActivity.this, "Personal Security Lock ON ho gaya!", Toast.LENGTH_SHORT).show();
                        refreshUiState();
                    }
                });
            }
        } else {
            if (!AppLockManager.canAuthenticateSystem(this)) {
                showNoPhoneLockDialog();
                return;
            }
            runSystemVerification(PENDING_ENABLE_SYSTEM, "Enable System Lock", "Lock ON karne ke liye verify karein");
        }
    }

    private void onPersonalModeTapped() {
        boolean en = AppLockManager.isEnabled(this);
        int curMode = AppLockManager.getLockMode(this);
        final boolean hasPersonal = AppLockManager.hasPersonalCredential(this);

        if (en && curMode == AppLockManager.MODE_PERSONAL) {
            runCurrentLockVerification("Manage Personal Lock", "Change karne ke liye current lock verify karein", new Runnable() {
                @Override public void run() { showPersonalTypeChooser(true); }
            });
            return;
        }

        runCurrentLockVerification("Switch to Personal Lock", "Pehle current lock verify karein", new Runnable() {
            @Override
            public void run() {
                if (hasPersonal) {
                    String savedLbl = "Saved " + AppLockManager.getPersonalTypeLabel(AppLockManager.getPersonalType(SecuritySettingsActivity.this)) + " Use Karein";
                    String[] opts = {savedLbl, "Naya 6-Digit PIN Set Karein", "Naya Password Set Karein", "Naya Pattern Set Karein"};
                    new AlertDialog.Builder(SecuritySettingsActivity.this)
                        .setTitle("Personal Security Lock")
                        .setItems(opts, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                if (which == 0) {
                                    AppLockManager.setLockMode(SecuritySettingsActivity.this, AppLockManager.MODE_PERSONAL);
                                    AppLockManager.setEnabled(SecuritySettingsActivity.this, true);
                                    Toast.makeText(SecuritySettingsActivity.this, "Personal Security Lock active ho gaya!", Toast.LENGTH_SHORT).show();
                                    refreshUiState();
                                } else if (which == 1) {
                                    openPersonalSetup(AppLockManager.PERSONAL_PIN, true);
                                } else if (which == 2) {
                                    openPersonalSetup(AppLockManager.PERSONAL_PASSWORD, true);
                                } else {
                                    openPersonalSetup(AppLockManager.PERSONAL_PATTERN, true);
                                }
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                } else {
                    showPersonalTypeChooser(true);
                }
            }
        });
    }

    private void onSystemModeTapped() {
        if (AppLockManager.isEnabled(this) && AppLockManager.getLockMode(this) == AppLockManager.MODE_SYSTEM) {
            Toast.makeText(this, "System Lock pehle se active hai", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!AppLockManager.canAuthenticateSystem(this)) {
            showNoPhoneLockDialog();
            return;
        }
        runCurrentLockVerification("Switch to System Lock", "Pehle current lock verify karein", new Runnable() {
            @Override
            public void run() {
                runSystemVerification(PENDING_ENABLE_SYSTEM, "Activate System Lock", "Phone Fingerprint ya Lock verify karein");
            }
        });
    }

    private void requestPersonalSetup(final int type, final boolean activateNow) {
        runCurrentLockVerification("Verify Current Lock", "Naya personal lock set karne se pehle verify karein", new Runnable() {
            @Override public void run() { openPersonalSetup(type, activateNow); }
        });
    }

    private void showPersonalTypeChooser(final boolean activateNow) {
        String[] opts = {
            "6-Digit PIN (sirf numbers)",
            "Password (letters, numbers ya symbols)",
            "Pattern Lock (3x3 dots)"
        };
        new AlertDialog.Builder(this)
            .setTitle("Personal Lock Type Chuno")
            .setItems(opts, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    if (which == 0) openPersonalSetup(AppLockManager.PERSONAL_PIN, activateNow);
                    else if (which == 1) openPersonalSetup(AppLockManager.PERSONAL_PASSWORD, activateNow);
                    else openPersonalSetup(AppLockManager.PERSONAL_PATTERN, activateNow);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void openPersonalSetup(int type, boolean activateNow) {
        if (type == AppLockManager.PERSONAL_PATTERN) {
            showPatternSetupDialog(activateNow);
        } else {
            showPinOrPwdSetupDialog(type, activateNow);
        }
    }

    private Dialog makeDarkDialog() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setCanceledOnTouchOutside(false);
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        return d;
    }

    private void attachDarkDialogBox(Dialog d, LinearLayout box) {
        d.setContentView(box);
        if (d.getWindow() != null) {
            d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        d.show();
    }

    private void showPinOrPwdSetupDialog(final int type, final boolean activateNow) {
        final boolean isPin = (type == AppLockManager.PERSONAL_PIN);
        final Dialog dlg = makeDarkDialog();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(cardBg("#1A1E26", 16, "#384152", 1));
        box.setPadding(dp(20), dp(18), dp(20), dp(18));

        TextView tvT = new TextView(this);
        tvT.setText(isPin ? "6-Digit Personal PIN Set Karein" : "Personal Password Set Karein");
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvT.setTypeface(null, Typeface.BOLD);
        box.addView(tvT);

        TextView tvS = new TextView(this);
        tvS.setText(isPin ? "Exact 6 numbers (0-9) likhein" : "4 se 32 characters (letters, numbers ya symbols)");
        tvS.setTextColor(Color.parseColor("#9BA4B5"));
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        slp.topMargin = dp(4);
        slp.bottomMargin = dp(12);
        box.addView(tvS, slp);

        final EditText et1 = new EditText(this);
        final EditText et2 = new EditText(this);
        int hiddenType = isPin
            ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        int visibleType = isPin
            ? InputType.TYPE_CLASS_NUMBER
            : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        InputFilter[] filters = new InputFilter[]{new InputFilter.LengthFilter(isPin ? 6 : 32)};

        et1.setHint(isPin ? "6-Digit PIN daalein" : "Password daalein");
        et1.setHintTextColor(Color.parseColor("#7E8799"));
        et1.setTextColor(Color.WHITE);
        et1.setSingleLine(true);
        et1.setFilters(filters);
        et1.setInputType(hiddenType);
        et1.setBackground(cardBg("#232833", 10, "#3E4759", 1));
        et1.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams e1Lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        e1Lp.bottomMargin = dp(10);
        box.addView(et1, e1Lp);

        et2.setHint(isPin ? "Confirm 6-Digit PIN" : "Confirm Password");
        et2.setHintTextColor(Color.parseColor("#7E8799"));
        et2.setTextColor(Color.WHITE);
        et2.setSingleLine(true);
        et2.setFilters(filters);
        et2.setInputType(hiddenType);
        et2.setBackground(cardBg("#232833", 10, "#3E4759", 1));
        et2.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.addView(et2, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        final boolean[] shown = {false};
        final int fHidden = hiddenType;
        final int fVisible = visibleType;
        final Button btnShow = new Button(this);
        btnShow.setText("Show / Hide");
        btnShow.setAllCaps(false);
        btnShow.setTextColor(Color.parseColor("#FF9800"));
        btnShow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btnShow.setBackground(null);
        btnShow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        btnShow.setPadding(0, dp(4), 0, dp(4));
        btnShow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shown[0] = !shown[0];
                int mode = shown[0] ? fVisible : fHidden;
                int s1 = et1.getSelectionEnd();
                int s2 = et2.getSelectionEnd();
                et1.setInputType(mode);
                et2.setInputType(mode);
                if (s1 >= 0 && s1 <= et1.length()) et1.setSelection(s1);
                if (s2 >= 0 && s2 <= et2.length()) et2.setSelection(s2);
            }
        });
        box.addView(btnShow);

        final TextView tvErr = new TextView(this);
        tvErr.setTextColor(Color.parseColor("#EF5350"));
        tvErr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvErr.setVisibility(View.GONE);
        box.addView(tvErr);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        brLp.topMargin = dp(12);

        Button btnCancel = new Button(this);
        btnCancel.setText("Cancel");
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(Color.WHITE);
        btnCancel.setBackground(cardBg("#2B313E", 10, "#434C5F", 1));
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(44), 1f);
        clp.rightMargin = dp(8);
        btnRow.addView(btnCancel, clp);

        Button btnSave = new Button(this);
        btnSave.setText("Save Lock");
        btnSave.setAllCaps(false);
        btnSave.setTextColor(Color.WHITE);
        btnSave.setTypeface(null, Typeface.BOLD);
        btnSave.setBackground(cardBg("#E67624", 10, null, 0));
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String v1 = et1.getText() != null ? et1.getText().toString() : "";
                String v2 = et2.getText() != null ? et2.getText().toString() : "";
                if (isPin && !AppLockManager.isValidPersonalPin(v1)) {
                    tvErr.setText("Exact 6 digits (0-9) daalein");
                    tvErr.setVisibility(View.VISIBLE);
                    return;
                }
                if (!isPin && !AppLockManager.isValidPersonalPassword(v1)) {
                    tvErr.setText("Password kam se kam 4 characters ka ho");
                    tvErr.setVisibility(View.VISIBLE);
                    return;
                }
                if (!v1.equals(v2)) {
                    tvErr.setText("Dono match nahi hue — dobara check karein");
                    tvErr.setVisibility(View.VISIBLE);
                    return;
                }
                if (AppLockManager.setPersonalCredential(SecuritySettingsActivity.this, type, v1)) {
                    AppLockManager.setLockMode(SecuritySettingsActivity.this, AppLockManager.MODE_PERSONAL);
                    if (activateNow) AppLockManager.setEnabled(SecuritySettingsActivity.this, true);
                    Toast.makeText(SecuritySettingsActivity.this,
                        "Personal " + AppLockManager.getPersonalTypeLabel(type) + " save aur active ho gaya!",
                        Toast.LENGTH_SHORT).show();
                    dlg.dismiss();
                    refreshUiState();
                } else {
                    tvErr.setText("Save nahi ho paya, dobara try karein");
                    tvErr.setVisibility(View.VISIBLE);
                }
            }
        });
        btnRow.addView(btnSave, new LinearLayout.LayoutParams(0, dp(44), 1f));
        box.addView(btnRow, brLp);

        attachDarkDialogBox(dlg, box);
    }

    private void showPatternSetupDialog(final boolean activateNow) {
        final Dialog dlg = makeDarkDialog();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(cardBg("#1A1E26", 16, "#384152", 1));
        box.setPadding(dp(18), dp(18), dp(18), dp(16));

        TextView tvT = new TextView(this);
        tvT.setText("Personal Pattern Set Karein");
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvT.setTypeface(null, Typeface.BOLD);
        box.addView(tvT);

        final TextView tvHint = new TextView(this);
        tvHint.setText("Kam se kam 4 dots jodkar pattern draw karein");
        tvHint.setTextColor(Color.parseColor("#9BA4B5"));
        tvHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
        tvHint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        hlp.topMargin = dp(4);
        hlp.bottomMargin = dp(10);
        box.addView(tvHint, hlp);

        final PatternLockView pv = new PatternLockView(this);
        final String[] firstPat = {""};
        pv.setPatternListener(new PatternLockView.PatternListener() {
            @Override public void onPatternStart() {}

            @Override
            public void onPatternComplete(final String pat) {
                if (firstPat[0].isEmpty()) {
                    if (!AppLockManager.isValidPersonalPattern(pat)) {
                        pv.showErrorAndClear();
                        tvHint.setText("Kam se kam 4 dots jodein — dobara draw karein");
                        tvHint.setTextColor(Color.parseColor("#EF5350"));
                        return;
                    }
                    firstPat[0] = pat;
                    pv.showSuccess();
                    tvHint.setText("Confirm karne ke liye wahi pattern dobara draw karein");
                    tvHint.setTextColor(Color.parseColor("#34C769"));
                    uiHandler.postDelayed(new Runnable() {
                        @Override public void run() { if (!isFinishing() && dlg.isShowing()) pv.clear(); }
                    }, 320L);
                } else {
                    if (pat.equals(firstPat[0])) {
                        if (AppLockManager.setPersonalCredential(SecuritySettingsActivity.this, AppLockManager.PERSONAL_PATTERN, pat)) {
                            pv.showSuccess();
                            AppLockManager.setLockMode(SecuritySettingsActivity.this, AppLockManager.MODE_PERSONAL);
                            if (activateNow) AppLockManager.setEnabled(SecuritySettingsActivity.this, true);
                            Toast.makeText(SecuritySettingsActivity.this, "Personal Pattern save aur active ho gaya!", Toast.LENGTH_SHORT).show();
                            uiHandler.postDelayed(new Runnable() {
                                @Override
                                public void run() {
                                    if (!isFinishing() && dlg.isShowing()) dlg.dismiss();
                                    refreshUiState();
                                }
                            }, 260L);
                        }
                    } else {
                        pv.showErrorAndClear();
                        tvHint.setText("Match nahi hua — dobara draw karein");
                        tvHint.setTextColor(Color.parseColor("#EF5350"));
                    }
                }
            }
        });
        box.addView(pv, new LinearLayout.LayoutParams(dp(260), dp(260)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rlp.topMargin = dp(10);

        Button btnReset = new Button(this);
        btnReset.setText("Redraw");
        btnReset.setAllCaps(false);
        btnReset.setTextColor(Color.parseColor("#FF9800"));
        btnReset.setBackground(cardBg("#262C38", 10, "#434C5F", 1));
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                firstPat[0] = "";
                pv.clear();
                tvHint.setText("Kam se kam 4 dots jodkar pattern draw karein");
                tvHint.setTextColor(Color.parseColor("#9BA4B5"));
            }
        });
        LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        rsLp.rightMargin = dp(8);
        row.addView(btnReset, rsLp);

        Button btnCancel = new Button(this);
        btnCancel.setText("Cancel");
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(Color.WHITE);
        btnCancel.setBackground(cardBg("#2B313E", 10, "#434C5F", 1));
        btnCancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dlg.dismiss(); }
        });
        row.addView(btnCancel, new LinearLayout.LayoutParams(0, dp(42), 1f));
        box.addView(row, rlp);

        attachDarkDialogBox(dlg, box);
    }

    private void showPersonalVerifyDialog(String title, String subtitle, final Runnable onOk) {
        int rem = AppLockManager.getLockoutRemainingSec(this);
        if (rem > 0) {
            Toast.makeText(this, "Bohot galat attempts — " + rem + "s baad try karein", Toast.LENGTH_SHORT).show();
            return;
        }
        final int pType = AppLockManager.getPersonalType(this);
        final Dialog dlg = makeDarkDialog();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackground(cardBg("#1A1E26", 16, "#384152", 1));
        box.setPadding(dp(20), dp(18), dp(20), dp(16));

        TextView tvT = new TextView(this);
        tvT.setText(title);
        tvT.setTextColor(Color.WHITE);
        tvT.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        tvT.setTypeface(null, Typeface.BOLD);
        box.addView(tvT);

        final TextView tvS = new TextView(this);
        tvS.setText(subtitle + " (" + AppLockManager.getPersonalTypeLabel(pType) + ")");
        tvS.setTextColor(Color.parseColor("#9BA4B5"));
        tvS.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tvS.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        slp.topMargin = dp(4);
        slp.bottomMargin = dp(12);
        box.addView(tvS, slp);

        if (pType == AppLockManager.PERSONAL_PATTERN) {
            final PatternLockView pv = new PatternLockView(this);
            pv.setPatternListener(new PatternLockView.PatternListener() {
                @Override public void onPatternStart() {}

                @Override
                public void onPatternComplete(String pat) {
                    if (AppLockManager.verifyPersonalCredential(SecuritySettingsActivity.this, pat)) {
                        pv.showSuccess();
                        uiHandler.postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                if (!isFinishing() && dlg.isShowing()) dlg.dismiss();
                                if (onOk != null) onOk.run();
                            }
                        }, 180L);
                    } else {
                        pv.showErrorAndClear();
                        int r = AppLockManager.getLockoutRemainingSec(SecuritySettingsActivity.this);
                        tvS.setText(r > 0 ? ("Cooldown: " + r + "s baad try karein") : "Galat pattern — dobara draw karein");
                        tvS.setTextColor(Color.parseColor("#EF5350"));
                    }
                }
            });
            box.addView(pv, new LinearLayout.LayoutParams(dp(256), dp(256)));
            Button btnC = makeActionBtn("Cancel", "#2B313E", "#434C5F");
            btnC.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dlg.dismiss(); }
            });
            box.addView(btnC);
        } else {
            final boolean isPin = (pType == AppLockManager.PERSONAL_PIN);
            final EditText et = new EditText(this);
            et.setHint(isPin ? "6-Digit PIN" : "Password");
            et.setHintTextColor(Color.parseColor("#7E8799"));
            et.setTextColor(Color.WHITE);
            et.setSingleLine(true);
            et.setFilters(new InputFilter[]{new InputFilter.LengthFilter(isPin ? 6 : 32)});
            et.setInputType(isPin
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD)
                : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
            et.setBackground(cardBg("#232833", 10, "#3E4759", 1));
            et.setPadding(dp(12), dp(10), dp(12), dp(10));
            box.addView(et, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rlp.topMargin = dp(12);

            Button btnC = new Button(this);
            btnC.setText("Cancel");
            btnC.setAllCaps(false);
            btnC.setTextColor(Color.WHITE);
            btnC.setBackground(cardBg("#2B313E", 10, "#434C5F", 1));
            btnC.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { dlg.dismiss(); }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, dp(44), 1f);
            clp.rightMargin = dp(8);
            row.addView(btnC, clp);

            Button btnV = new Button(this);
            btnV.setText("Verify");
            btnV.setAllCaps(false);
            btnV.setTextColor(Color.WHITE);
            btnV.setTypeface(null, Typeface.BOLD);
            btnV.setBackground(cardBg("#E67624", 10, null, 0));
            btnV.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    String val = et.getText() != null ? et.getText().toString() : "";
                    if (AppLockManager.verifyPersonalCredential(SecuritySettingsActivity.this, val)) {
                        dlg.dismiss();
                        if (onOk != null) onOk.run();
                    } else {
                        et.setText("");
                        int r = AppLockManager.getLockoutRemainingSec(SecuritySettingsActivity.this);
                        tvS.setText(r > 0 ? ("Cooldown: " + r + "s baad try karein") : "Galat code — dobara try karein");
                        tvS.setTextColor(Color.parseColor("#EF5350"));
                    }
                }
            });
            row.addView(btnV, new LinearLayout.LayoutParams(0, dp(44), 1f));
            box.addView(row, rlp);
        }

        attachDarkDialogBox(dlg, box);
    }

    private void onTestActiveLock() {
        if (AppLockManager.getLockMode(this) == AppLockManager.MODE_PERSONAL) {
            if (!AppLockManager.hasPersonalCredential(this)) {
                Toast.makeText(this, "Pehle Personal Lock set karein", Toast.LENGTH_SHORT).show();
                showPersonalTypeChooser(true);
                return;
            }
            showPersonalVerifyDialog("Test Personal Lock", "Apna Personal Lock test karein", new Runnable() {
                @Override
                public void run() {
                    Toast.makeText(SecuritySettingsActivity.this, "Personal Lock sahi kaam kar raha hai!", Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            if (!AppLockManager.canAuthenticateSystem(this)) {
                showNoPhoneLockDialog();
                return;
            }
            runSystemVerification(PENDING_TEST_SYSTEM, "Test System Lock", "Phone Fingerprint ya Lock test karein");
        }
    }

    private void showNoPhoneLockDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Phone Lock Set Nahi Hai")
            .setMessage("System Lock ke liye phone Settings mein Fingerprint ya PIN/Pattern set karein — ya Personal Security Lock chunein.")
            .setPositiveButton("Open Settings", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    AppLockManager.openBiometricSettings(SecuritySettingsActivity.this);
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private void onCredRowTapped() {
        boolean next = !AppLockManager.isAllowDeviceCred(this);
        if (!next && AppLockManager.getBiometricStatus(this) != AppLockManager.BIO_READY) {
            Toast.makeText(this, "Pehle Fingerprint enroll karein!", Toast.LENGTH_SHORT).show();
            return;
        }
        AppLockManager.setAllowDeviceCred(this, next);
        refreshUiState();
        Toast.makeText(this, next ? "System PIN fallback ON" : "Sirf Fingerprint mode ON", Toast.LENGTH_SHORT).show();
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

    private void runSystemVerification(final int action, String title, String subtitle) {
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
        Runnable cb = pendingCustomSuccess;
        pendingAction = PENDING_NONE;
        pendingCustomSuccess = null;
        cancelSig = null;

        if (!ok) {
            if (errMsg != null && !errMsg.isEmpty()) {
                Toast.makeText(this, errMsg, Toast.LENGTH_SHORT).show();
            }
            refreshUiState();
            return;
        }
        if (act == PENDING_ENABLE_SYSTEM) {
            AppLockManager.setLockMode(this, AppLockManager.MODE_SYSTEM);
            AppLockManager.setEnabled(this, true);
            Toast.makeText(this, "System Lock ON ho gaya!", Toast.LENGTH_SHORT).show();
        } else if (act == PENDING_TEST_SYSTEM) {
            Toast.makeText(this, "System Lock verify ho gaya!", Toast.LENGTH_SHORT).show();
        } else if (act == PENDING_CUSTOM_CB && cb != null) {
            cb.run();
        }
        refreshUiState();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppLockManager.REQ_DEVICE_CRED) {
            AppLockManager.setDeviceCredInFlight(false);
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
        uiHandler.removeCallbacksAndMessages(null);
        cancelActivePrompt();
        super.onDestroy();
    }
}
