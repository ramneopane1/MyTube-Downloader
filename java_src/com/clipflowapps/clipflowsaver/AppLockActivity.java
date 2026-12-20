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
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class AppLockActivity extends Activity {
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private TextView tvStatus;

    // System lock fields
    private CancellationSignal cancelSig;
    private boolean authInFlight = false;
    private boolean autoPromptAttempted = false;

    // Personal lock fields
    private int activeMode = AppLockManager.MODE_SYSTEM;
    private int personalType = AppLockManager.PERSONAL_NONE;
    private final View[] pinDots = new View[6];
    private final StringBuilder pinBuf = new StringBuilder();
    private PatternLockView patternView;
    private EditText etPassword;
    private Button btnPwdUnlock;
    private boolean personalInputEnabled = true;
    private boolean unlockedDone = false;

    private final Runnable verifyPinRun = new Runnable() {
        @Override
        public void run() {
            if (unlockedDone || isFinishing() || pinBuf.length() != 6) return;
            String attempt = pinBuf.toString();
            if (AppLockManager.verifyPersonalCredential(AppLockActivity.this, attempt)) {
                completeUnlock();
            } else {
                updatePinDots(true);
                int rem = AppLockManager.getLockoutRemainingSec(AppLockActivity.this);
                if (rem > 0) {
                    startCooldownTicker();
                } else if (tvStatus != null) {
                    tvStatus.setText("Galat 6-Digit PIN — dobara try karein");
                    tvStatus.setTextColor(Color.parseColor("#EF5350"));
                }
                uiHandler.postDelayed(pinResetRun, 550L);
            }
        }
    };

    private final Runnable pinResetRun = new Runnable() {
        @Override
        public void run() {
            if (unlockedDone || isFinishing()) return;
            pinBuf.setLength(0);
            updatePinDots(false);
        }
    };

    private final Runnable cooldownTickRun = new Runnable() {
        @Override
        public void run() {
            if (unlockedDone || isFinishing()) return;
            int rem = AppLockManager.getLockoutRemainingSec(AppLockActivity.this);
            if (rem > 0) {
                setPersonalInputState(false);
                if (tvStatus != null) {
                    tvStatus.setText("Bohot galat attempts — " + rem + "s baad try karein");
                    tvStatus.setTextColor(Color.parseColor("#EF5350"));
                }
                uiHandler.postDelayed(this, 1000L);
            } else {
                setPersonalInputState(true);
                if (tvStatus != null) {
                    tvStatus.setText(defaultPersonalStatus());
                    tvStatus.setTextColor(Color.parseColor("#D6DCE6"));
                }
            }
        }
    };

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        ));
    }

    private GradientDrawable roundBg(String hex, int radDp, String strokeHex, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor(ThemeSyncManager.mapSurfaceHex(this, hex)));
        g.setCornerRadius(dp(radDp));
        if (strokeHex != null && strokeDp > 0) {
            g.setStroke(dp(strokeDp), Color.parseColor(ThemeSyncManager.mapStrokeHex(this, strokeHex)));
        }
        return g;
    }

    private GradientDrawable ovalBg(String fillHex, String strokeHex, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(Color.parseColor(fillHex));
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
            p.setColor(ThemeSyncManager.getAccentColor(getContext()));
            p.setStrokeWidth(3.2f * u);
            RectF arch = new RectF(cx - 10 * u, cy - 20 * u, cx + 10 * u, cy);
            cv.drawArc(arch, 180, 180, false, p);
            cv.drawLine(cx - 10 * u, cy - 10 * u, cx - 10 * u, cy - 2 * u, p);
            cv.drawLine(cx + 10 * u, cy - 10 * u, cx + 10 * u, cy - 2 * u, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawRoundRect(new RectF(cx - 15 * u, cy - 4 * u, cx + 15 * u, cy + 19 * u), 5 * u, 5 * u, p);
            p.setColor(ThemeSyncManager.bgColor(getContext()));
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
            if (w != null) {
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                if (Build.VERSION.SDK_INT >= 21) {
                    ThemeSyncManager.syncSystemBars(this);
                }
            }
        } catch (Throwable ignored) {}

        if (!AppLockManager.isEnabled(this) || !AppLockManager.isLocked()) {
            finishNoAnim();
            return;
        }
        AppLockManager.setLockActivityStarted(true);

        activeMode = AppLockManager.getLockMode(this);
        if (!AppLockManager.canAuthenticateAny(this)) {
            String msg = (activeMode == AppLockManager.MODE_PERSONAL)
                ? "Personal lock set nahi mila — MyTube unlock kiya gaya."
                : "Phone lock hataya hua mila — MyTube unlock kiya gaya.";
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            completeUnlock();
            return;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(ThemeSyncManager.bgColor(this));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(ThemeSyncManager.bgColor(this));
        root.setPadding(dp(24), dp(24), dp(24), dp(24));

        LinearLayout iconBadge = new LinearLayout(this);
        iconBadge.setGravity(Gravity.CENTER);
        iconBadge.setBackground(roundBg("#1E1A16", 40, "#E67624", 2));
        iconBadge.addView(new PadlockIconView(this), new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(dp(76), dp(76));
        ibLp.bottomMargin = dp(16);
        root.addView(iconBadge, ibLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText("MyTube Locked");
        tvTitle.setTextColor(ThemeSyncManager.textPrimary(this));
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        root.addView(tvTitle);

        if (activeMode == AppLockManager.MODE_PERSONAL) {
            buildPersonalUi(root);
        } else {
            buildSystemUi(root);
        }

        scroll.addView(root);
        ThemeSyncManager.rethemeTextTree(scroll, this);
        setContentView(scroll);

        if (activeMode == AppLockManager.MODE_PERSONAL && AppLockManager.getLockoutRemainingSec(this) > 0) {
            startCooldownTicker();
        }
    }

    private void buildSystemUi(LinearLayout root) {
        TextView tvSub = new TextView(this);
        tvSub.setText("Phone Fingerprint ya System Lock se app kholein");
        tvSub.setTextColor(Color.parseColor("#A0A8B8"));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tvSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(8);
        subLp.bottomMargin = dp(24);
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

        Button btnUnlock = new Button(this);
        btnUnlock.setText("Fingerprint se Unlock Karein");
        btnUnlock.setAllCaps(false);
        btnUnlock.setTextColor(Color.WHITE);
        btnUnlock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btnUnlock.setTypeface(null, Typeface.BOLD);
        btnUnlock.setBackground(roundBg("#E67624", 12, null, 0));
        btnUnlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startAuthPrompt(); }
        });
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        );
        uLp.bottomMargin = dp(12);
        root.addView(btnUnlock, uLp);

        Button btnPinFallback = new Button(this);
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
    }

    private String defaultPersonalStatus() {
        if (personalType == AppLockManager.PERSONAL_PIN) return "6-Digit Personal PIN daalein";
        if (personalType == AppLockManager.PERSONAL_PASSWORD) return "Apna Personal Password daalein";
        if (personalType == AppLockManager.PERSONAL_PATTERN) return "Apna Personal Pattern draw karein";
        return "Personal Lock verify karein";
    }

    private void buildPersonalUi(LinearLayout root) {
        personalType = AppLockManager.getPersonalType(this);

        TextView tvSub = new TextView(this);
        tvSub.setText("Personal Security Lock");
        tvSub.setTextColor(Color.parseColor("#FF9800"));
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvSub.setTypeface(null, Typeface.BOLD);
        tvSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(8);
        root.addView(tvSub, subLp);

        tvStatus = new TextView(this);
        tvStatus.setText(defaultPersonalStatus());
        tvStatus.setTextColor(Color.parseColor("#D6DCE6"));
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tvStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        stLp.bottomMargin = dp(18);
        root.addView(tvStatus, stLp);

        if (personalType == AppLockManager.PERSONAL_PIN) {
            buildPersonalPinKeypad(root);
        } else if (personalType == AppLockManager.PERSONAL_PASSWORD) {
            buildPersonalPasswordUi(root);
        } else if (personalType == AppLockManager.PERSONAL_PATTERN) {
            buildPersonalPatternUi(root);
        } else {
            completeUnlock();
        }
    }

    private void buildPersonalPinKeypad(LinearLayout root) {
        LinearLayout dotsRow = new LinearLayout(this);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        for (int i = 0; i < 6; i++) {
            View dot = new View(this);
            dot.setBackground(ovalBg("#1A1E26", "#6D7689", 2));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(16), dp(16));
            if (i < 5) dlp.rightMargin = dp(14);
            dotsRow.addView(dot, dlp);
            pinDots[i] = dot;
        }
        LinearLayout.LayoutParams drLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        drLp.bottomMargin = dp(24);
        root.addView(dotsRow, drLp);

        String[][] keys = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"CLR", "0", "\u232B"}
        };
        LinearLayout pad = new LinearLayout(this);
        pad.setOrientation(LinearLayout.VERTICAL);
        pad.setGravity(Gravity.CENTER);

        for (int r = 0; r < keys.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r][c];
                Button b = new Button(this);
                b.setText(k);
                b.setAllCaps(false);
                boolean isAction = k.equals("CLR") || k.equals("\u232B");
                b.setTextColor(isAction ? Color.parseColor("#FFB454") : Color.WHITE);
                b.setTextSize(TypedValue.COMPLEX_UNIT_SP, isAction ? 14 : 21);
                b.setTypeface(null, Typeface.BOLD);
                b.setBackground(roundBg(isAction ? "#1B202A" : "#232833", 14, "#3A4254", 1));
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { onPinKeyTap(k); }
                });
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(76), dp(58));
                if (c < 2) blp.rightMargin = dp(12);
                row.addView(b, blp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            if (r < 3) rlp.bottomMargin = dp(12);
            pad.addView(row, rlp);
        }
        root.addView(pad);
    }

    private void onPinKeyTap(String k) {
        if (!personalInputEnabled || unlockedDone) return;
        if (AppLockManager.getLockoutRemainingSec(this) > 0) {
            startCooldownTicker();
            return;
        }
        uiHandler.removeCallbacks(pinResetRun);
        uiHandler.removeCallbacks(verifyPinRun);
        if ("CLR".equals(k)) {
            pinBuf.setLength(0);
            updatePinDots(false);
            if (tvStatus != null) {
                tvStatus.setText(defaultPersonalStatus());
                tvStatus.setTextColor(Color.parseColor("#D6DCE6"));
            }
            return;
        }
        if ("\u232B".equals(k)) {
            if (pinBuf.length() > 0) pinBuf.deleteCharAt(pinBuf.length() - 1);
            updatePinDots(false);
            return;
        }
        if (pinBuf.length() < 6) {
            pinBuf.append(k);
            updatePinDots(false);
            if (pinBuf.length() == 6) {
                uiHandler.postDelayed(verifyPinRun, 90L);
            }
        }
    }

    private void updatePinDots(boolean error) {
        int len = pinBuf.length();
        for (int i = 0; i < 6; i++) {
            if (pinDots[i] == null) continue;
            if (error) {
                pinDots[i].setBackground(ovalBg("#EF5350", "#EF5350", 2));
            } else if (i < len) {
                pinDots[i].setBackground(ovalBg("#E67624", "#FF9800", 2));
            } else {
                pinDots[i].setBackground(ovalBg("#1A1E26", "#6D7689", 2));
            }
        }
    }

    private void buildPersonalPasswordUi(LinearLayout root) {
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setBackground(roundBg("#1E232E", 12, "#3A4254", 1));
        inputRow.setPadding(dp(12), dp(4), dp(8), dp(4));

        etPassword = new EditText(this);
        etPassword.setHint("Password likhein");
        etPassword.setHintTextColor(Color.parseColor("#7D879A"));
        etPassword.setTextColor(Color.WHITE);
        etPassword.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        etPassword.setSingleLine(true);
        etPassword.setBackground(null);
        etPassword.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        etPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etPassword.setImeOptions(EditorInfo.IME_ACTION_DONE);
        etPassword.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submitPersonalPassword();
                    return true;
                }
                return false;
            }
        });
        inputRow.addView(etPassword, new LinearLayout.LayoutParams(0, dp(48), 1f));

        final boolean[] shown = {false};
        final Button btnShow = new Button(this);
        btnShow.setText("Show");
        btnShow.setAllCaps(false);
        btnShow.setTextColor(Color.parseColor("#FF9800"));
        btnShow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        btnShow.setBackground(roundBg("#2A303E", 8, null, 0));
        btnShow.setPadding(dp(10), 0, dp(10), 0);
        btnShow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shown[0] = !shown[0];
                int sel = etPassword.getSelectionEnd();
                etPassword.setInputType(shown[0]
                    ? (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    : (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD));
                if (sel >= 0 && sel <= etPassword.length()) etPassword.setSelection(sel);
                btnShow.setText(shown[0] ? "Hide" : "Show");
            }
        });
        inputRow.addView(btnShow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

        LinearLayout.LayoutParams irLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        irLp.bottomMargin = dp(16);
        root.addView(inputRow, irLp);

        btnPwdUnlock = new Button(this);
        btnPwdUnlock.setText("Unlock MyTube");
        btnPwdUnlock.setAllCaps(false);
        btnPwdUnlock.setTextColor(Color.WHITE);
        btnPwdUnlock.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btnPwdUnlock.setTypeface(null, Typeface.BOLD);
        btnPwdUnlock.setBackground(roundBg("#E67624", 12, null, 0));
        btnPwdUnlock.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { submitPersonalPassword(); }
        });
        root.addView(btnPwdUnlock, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
        ));

        etPassword.requestFocus();
        uiHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!unlockedDone && !isFinishing() && etPassword != null) {
                        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                        if (imm != null) imm.showSoftInput(etPassword, InputMethodManager.SHOW_IMPLICIT);
                    }
                } catch (Throwable ignored) {}
            }
        }, 180L);
    }

    private void submitPersonalPassword() {
        if (!personalInputEnabled || unlockedDone || etPassword == null) return;
        if (AppLockManager.getLockoutRemainingSec(this) > 0) {
            startCooldownTicker();
            return;
        }
        String pwd = etPassword.getText() != null ? etPassword.getText().toString() : "";
        if (pwd.isEmpty()) {
            if (tvStatus != null) {
                tvStatus.setText("Pehle password likhein");
                tvStatus.setTextColor(Color.parseColor("#EF5350"));
            }
            return;
        }
        if (AppLockManager.verifyPersonalCredential(this, pwd)) {
            try {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(etPassword.getWindowToken(), 0);
            } catch (Throwable ignored) {}
            completeUnlock();
        } else {
            etPassword.setText("");
            int rem = AppLockManager.getLockoutRemainingSec(this);
            if (rem > 0) {
                startCooldownTicker();
            } else if (tvStatus != null) {
                tvStatus.setText("Galat password — dobara try karein");
                tvStatus.setTextColor(Color.parseColor("#EF5350"));
            }
        }
    }

    private void buildPersonalPatternUi(LinearLayout root) {
        patternView = new PatternLockView(this);
        patternView.setPatternListener(new PatternLockView.PatternListener() {
            @Override
            public void onPatternStart() {
                if (tvStatus != null && AppLockManager.getLockoutRemainingSec(AppLockActivity.this) == 0) {
                    tvStatus.setText(defaultPersonalStatus());
                    tvStatus.setTextColor(Color.parseColor("#D6DCE6"));
                }
            }

            @Override
            public void onPatternComplete(String pattern) {
                if (!personalInputEnabled || unlockedDone) return;
                if (AppLockManager.getLockoutRemainingSec(AppLockActivity.this) > 0) {
                    patternView.clear();
                    startCooldownTicker();
                    return;
                }
                if (AppLockManager.verifyPersonalCredential(AppLockActivity.this, pattern)) {
                    patternView.showSuccess();
                    uiHandler.postDelayed(new Runnable() {
                        @Override public void run() { completeUnlock(); }
                    }, 180L);
                } else {
                    patternView.showErrorAndClear();
                    int rem = AppLockManager.getLockoutRemainingSec(AppLockActivity.this);
                    if (rem > 0) {
                        startCooldownTicker();
                    } else if (tvStatus != null) {
                        tvStatus.setText("Galat pattern — dobara draw karein");
                        tvStatus.setTextColor(Color.parseColor("#EF5350"));
                    }
                }
            }
        });
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(276), dp(276));
        pvLp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(patternView, pvLp);
    }

    private void setPersonalInputState(boolean enabled) {
        personalInputEnabled = enabled;
        if (patternView != null) patternView.setInputEnabled(enabled);
        if (etPassword != null) etPassword.setEnabled(enabled);
        if (btnPwdUnlock != null) btnPwdUnlock.setEnabled(enabled);
    }

    private void startCooldownTicker() {
        uiHandler.removeCallbacks(cooldownTickRun);
        uiHandler.post(cooldownTickRun);
    }

    private final Runnable autoPromptRun = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || unlockedDone || !AppLockManager.isLocked()) return;
            if (authInFlight || AppLockManager.isBioPromptRunning() || AppLockManager.isDeviceCredInFlight()) return;
            startAuthPrompt();
        }
    };

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!unlockedDone) {
            AppLockManager.setLockActivityStarted(true);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppLockManager.applySecureWindowFlag(this);
        if (unlockedDone || !AppLockManager.isEnabled(this) || !AppLockManager.isLocked()) {
            finishNoAnim();
            return;
        }
        AppLockManager.setLockActivityStarted(true);
    }

    @Override
    protected void onStop() {
        uiHandler.removeCallbacks(autoPromptRun);
        if (!AppLockManager.isBioPromptRunning() && !AppLockManager.isDeviceCredInFlight()) {
            AppLockManager.setLockActivityStarted(false);
            if (!unlockedDone && AppLockManager.isLocked()) {
                autoPromptAttempted = false;
            }
        }
        super.onStop();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (activeMode == AppLockManager.MODE_SYSTEM
            && hasFocus && !unlockedDone && AppLockManager.isLocked()
            && !authInFlight && !autoPromptAttempted
            && !AppLockManager.isBioPromptRunning()
            && !AppLockManager.isDeviceCredInFlight()) {
            autoPromptAttempted = true;
            uiHandler.removeCallbacks(autoPromptRun);
            uiHandler.postDelayed(autoPromptRun, 140L);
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
        uiHandler.removeCallbacksAndMessages(null);
        AppLockManager.setLockActivityStarted(false);
        AppLockManager.markUnlocked();
        finishNoAnim();
    }

    private void startAuthPrompt() {
        if (activeMode != AppLockManager.MODE_SYSTEM || isFinishing() || unlockedDone) return;
        if (authInFlight || AppLockManager.isBioPromptRunning() || AppLockManager.isDeviceCredInFlight()) return;
        if (!AppLockManager.canAuthenticateSystem(this)) {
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
            "Phone Fingerprint ya System Lock se verify karein",
            "Cancel",
            allowCred,
            new AppLockManager.AuthListener() {
                @Override
                public void onSuccess() {
                    runOnUiThread(new Runnable() {
                        @Override public void run() { completeUnlock(); }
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
        uiHandler.removeCallbacksAndMessages(null);
        if (!isChangingConfigurations()) {
            AppLockManager.setDeviceCredInFlight(false);
        }
        AppLockManager.setLockActivityStarted(false);
        cancelPrompt();
        super.onDestroy();
    }
}
