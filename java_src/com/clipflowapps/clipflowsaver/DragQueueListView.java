package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ListView;

public class DragQueueListView extends ListView {
    public interface DragListener {
        void onSwap(int from, int to);
        void onDrop();
    }

    public static class DragHandleView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int barColor;

        public DragHandleView(Context c, int color) {
            super(c);
            this.barColor = color;
            setTag("drag_handle");
            setFocusable(false);
            setFocusableInTouchMode(false);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f;
            float halfW = Math.min(w * 0.27f, h * 0.25f);
            float gap = Math.max(4f, h * 0.095f);
            p.setColor(barColor);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(3f, h * 0.055f));
            cv.drawLine(cx - halfW, cy - gap, cx + halfW, cy - gap, p);
            cv.drawLine(cx - halfW, cy + gap, cx + halfW, cy + gap, p);
        }
    }

    public static class LocateIconView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;

        public LocateIconView(Context c, int color) {
            super(c);
            this.color = color;
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f, cy = h / 2f, u = Math.min(w, h) * 0.27f;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(Math.max(2.5f, u * 0.20f));
            cv.drawCircle(cx, cy, u * 0.68f, p);
            cv.drawLine(cx, cy - u * 1.05f, cx, cy - u * 0.68f, p);
            cv.drawLine(cx, cy + u * 0.68f, cx, cy + u * 1.05f, p);
            cv.drawLine(cx - u * 1.05f, cy, cx - u * 0.68f, cy, p);
            cv.drawLine(cx + u * 0.68f, cy, cx + u * 1.05f, cy, p);
            p.setStyle(Paint.Style.FILL);
            cv.drawCircle(cx, cy, u * 0.22f, p);
        }
    }

    private DragListener dragListener;
    private boolean isDragging = false;
    private int dragPos = -1;
    private int dragY = 0;
    private int touchOffsetY = 0;
    private int dragHeight = 0;
    private Bitmap dragBmp = null;
    private int autoScrollSpeed = 0;

    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Runnable autoScrollRunnable = new Runnable() {
        @Override
        public void run() {
            if (!isDragging || autoScrollSpeed == 0) return;
            try {
                scrollListBy(autoScrollSpeed);
                handleHover(dragY);
                invalidate();
            } catch (Throwable ignored) {}
            postOnAnimation(this);
        }
    };

    public DragQueueListView(Context context) {
        super(context);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setColor(0xEEFF8800);
        borderPaint.setStrokeWidth(dp(2));
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0x55000000);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    public void setDragListener(DragListener l) {
        this.dragListener = l;
    }

    public int getDraggingPos() {
        return isDragging ? dragPos : -1;
    }

    private Bitmap captureRow(View v) {
        int w = v.getWidth(), h = v.getHeight();
        if (w <= 0 || h <= 0) return null;
        try {
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(0xEE262626);
            v.draw(c);
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && dragListener != null && getCount() > 1) {
            int x = (int) ev.getX();
            int y = (int) ev.getY();
            int pos = pointToPosition(x, y);
            if (pos != INVALID_POSITION) {
                View child = getChildAt(pos - getFirstVisiblePosition());
                if (child != null) {
                    View handle = child.findViewWithTag("drag_handle");
                    if (handle != null && handle.getVisibility() == VISIBLE) {
                        int[] rowLoc = new int[2];
                        int[] hLoc = new int[2];
                        child.getLocationOnScreen(rowLoc);
                        handle.getLocationOnScreen(hLoc);
                        int relLeft = hLoc[0] - rowLoc[0];
                        int relRight = relLeft + handle.getWidth();
                        if (x >= relLeft - dp(8) && x <= relRight + dp(10)) {
                            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                            startDrag(child, pos, y);
                            return true;
                        }
                    }
                }
            }
        }
        return super.onInterceptTouchEvent(ev);
    }

    private void startDrag(View child, int pos, int y) {
        if (dragBmp != null && !dragBmp.isRecycled()) {
            try { dragBmp.recycle(); } catch (Throwable ignored) {}
        }
        dragBmp = captureRow(child);
        if (dragBmp == null) return;
        isDragging = true;
        dragPos = pos;
        dragY = y;
        touchOffsetY = y - child.getTop();
        dragHeight = Math.max(dp(44), child.getHeight());
        child.setAlpha(0.15f);
        autoScrollSpeed = 0;
        invalidate();
    }

    private void handleHover(int y) {
        if (!isDragging || dragListener == null) return;
        int centerY = y - touchOffsetY + (dragHeight / 2);
        int clampedY = Math.max(1, Math.min(Math.max(1, getHeight() - 2), centerY));
        int target = pointToPosition(getWidth() / 2, clampedY);
        if (target == INVALID_POSITION) {
            if (centerY <= 2) target = getFirstVisiblePosition();
            else if (centerY >= getHeight() - 2) target = getLastVisiblePosition();
        }
        if (target != INVALID_POSITION && target != dragPos && target >= 0 && target < getCount()) {
            int from = dragPos;
            dragPos = target;
            dragListener.onSwap(from, target);
        }
    }

    private void updateAutoScroll(int y) {
        int h = getHeight();
        if (h <= 0) return;
        int zone = Math.max(dp(52), h / 5);
        int maxSpd = Math.max(dp(8), dp(14));
        int newSpd = 0;
        if (y < zone) {
            float ratio = Math.min(1f, (zone - y) / (float) zone);
            newSpd = -Math.max(dp(3), Math.round(maxSpd * ratio));
        } else if (y > h - zone) {
            float ratio = Math.min(1f, (y - (h - zone)) / (float) zone);
            newSpd = Math.max(dp(3), Math.round(maxSpd * ratio));
        }
        boolean wasZero = (autoScrollSpeed == 0);
        autoScrollSpeed = newSpd;
        if (newSpd != 0 && wasZero) {
            removeCallbacks(autoScrollRunnable);
            postOnAnimation(autoScrollRunnable);
        } else if (newSpd == 0) {
            removeCallbacks(autoScrollRunnable);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!isDragging) return super.onTouchEvent(ev);
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_MOVE) {
            dragY = (int) ev.getY();
            handleHover(dragY);
            updateAutoScroll(dragY);
            invalidate();
            return true;
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            stopDrag();
            return true;
        }
        return true;
    }

    private void stopDrag() {
        removeCallbacks(autoScrollRunnable);
        autoScrollSpeed = 0;
        isDragging = false;
        dragPos = -1;
        if (dragBmp != null && !dragBmp.isRecycled()) {
            try { dragBmp.recycle(); } catch (Throwable ignored) {}
        }
        dragBmp = null;
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setAlpha(1.0f);
        }
        if (dragListener != null) dragListener.onDrop();
        invalidate();
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        if (isDragging && dragBmp != null && !dragBmp.isRecycled()) {
            int top = Math.max(0, Math.min(Math.max(0, getHeight() - dragHeight), dragY - touchOffsetY));
            int pad = dp(4);
            canvas.drawRoundRect(new RectF(pad, top + dp(4), getWidth() - pad, top + dragHeight + dp(4)), dp(10), dp(10), shadowPaint);
            canvas.drawBitmap(dragBmp, 0, top, overlayPaint);
            canvas.drawRoundRect(new RectF(dp(2), top + dp(1), getWidth() - dp(2), top + dragHeight - dp(1)), dp(8), dp(8), borderPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(autoScrollRunnable);
        if (dragBmp != null && !dragBmp.isRecycled()) {
            try { dragBmp.recycle(); } catch (Throwable ignored) {}
            dragBmp = null;
        }
        super.onDetachedFromWindow();
    }
}
