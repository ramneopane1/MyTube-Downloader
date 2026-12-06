package com.clipflowapps.clipflowsaver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public class OverlayContainerView extends LinearLayout {
    private View.OnClickListener mDismissListener;
    private boolean mDismissed = false;
    private boolean mHadFocus = false;
    private long mAttachTimeMs = 0L;
    private BroadcastReceiver mReceiver;
    private Context mRegContext;
    private Object mBackDispatcher;
    private Object mBackCallback;

    public OverlayContainerView(Context context) {
        super(context);
    }

    public void setDismissListener(View.OnClickListener listener) {
        mDismissListener = listener;
    }

    private void triggerDismiss() {
        if (mDismissed) return;
        mDismissed = true;
        final View.OnClickListener cb = mDismissListener;
        if (cb != null) {
            post(new Runnable() {
                @Override
                public void run() {
                    try {
                        cb.onClick(OverlayContainerView.this);
                    } catch (Throwable ignored) {}
                }
            });
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mDismissed = false;
        mHadFocus = false;
        mAttachTimeMs = SystemClock.uptimeMillis();

        // Listen for Home key, Recent Apps, HyperOS fullscreen gestures, and Screen Lock
        try {
            mRegContext = getContext().getApplicationContext();
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            mReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    triggerDismiss();
                }
            };
            boolean registered = false;
            if (Build.VERSION.SDK_INT >= 33) {
                try {
                    Method reg = Context.class.getMethod(
                        "registerReceiver",
                        BroadcastReceiver.class,
                        IntentFilter.class,
                        int.class
                    );
                    reg.invoke(mRegContext, mReceiver, filter, Integer.valueOf(2));
                    registered = true;
                } catch (Throwable ignored) {}
            }
            if (!registered) {
                mRegContext.registerReceiver(mReceiver, filter);
            }
        } catch (Throwable ignored) {}

        // Android 13+ Predictive Back gesture callback (registered after attach)
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Method findDisp = View.class.getMethod("findOnBackInvokedDispatcher");
                Object disp = findDisp.invoke(this);
                if (disp != null) {
                    Class<?> cbCls = Class.forName("android.window.OnBackInvokedCallback");
                    Object proxy = Proxy.newProxyInstance(
                        cbCls.getClassLoader(),
                        new Class<?>[]{ cbCls },
                        new InvocationHandler() {
                            @Override
                            public Object invoke(Object p, Method m, Object[] args) {
                                if ("onBackInvoked".equals(m.getName())) {
                                    triggerDismiss();
                                }
                                return null;
                            }
                        }
                    );
                    Method regCb = disp.getClass().getMethod("registerOnBackInvokedCallback", int.class, cbCls);
                    regCb.invoke(disp, Integer.valueOf(0), proxy);
                    mBackDispatcher = disp;
                    mBackCallback = proxy;
                }
            } catch (Throwable ignored) {}
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (mReceiver != null && mRegContext != null) {
            try { mRegContext.unregisterReceiver(mReceiver); } catch (Throwable ignored) {}
        }
        mReceiver = null;
        mRegContext = null;

        if (mBackDispatcher != null && mBackCallback != null) {
            try {
                Class<?> cbCls = Class.forName("android.window.OnBackInvokedCallback");
                Method unreg = mBackDispatcher.getClass().getMethod("unregisterOnBackInvokedCallback", cbCls);
                unreg.invoke(mBackDispatcher, mBackCallback);
            } catch (Throwable ignored) {}
        }
        mBackDispatcher = null;
        mBackCallback = null;
        super.onDetachedFromWindow();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) {
            mHadFocus = true;
        } else if (mHadFocus && (SystemClock.uptimeMillis() - mAttachTimeMs) > 250L) {
            triggerDismiss();
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event != null) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK
                    || code == KeyEvent.KEYCODE_HOME
                    || code == KeyEvent.KEYCODE_APP_SWITCH) {
                if (event.getAction() == KeyEvent.ACTION_UP || code != KeyEvent.KEYCODE_BACK) {
                    triggerDismiss();
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // When SystemUI steals touch for Home/Recents/Back/Shade gesture, root gets ACTION_CANCEL
        if (ev != null
                && ev.getActionMasked() == MotionEvent.ACTION_CANCEL
                && ev.getPointerCount() == 1
                && (SystemClock.uptimeMillis() - mAttachTimeMs) > 250L) {
            triggerDismiss();
        }
        return super.dispatchTouchEvent(ev);
    }
}
