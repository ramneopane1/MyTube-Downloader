package com.clipflowapps.clipflowsaver;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

public class PatternLockView extends View {
    public interface PatternListener {
        void onPatternStart();
        void onPatternComplete(String pattern);
    }

    private static final int STATE_NORMAL = 0;
    private static final int STATE_ERROR = 1;
    private static final int STATE_SUCCESS = 2;

    private final List<Integer> selected = new ArrayList<>();
    private final boolean[] used = new boolean[9];
    private final float[] dotX = new float[9];
    private final float[] dotY = new float[9];

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoClearRun = new Runnable() {
        @Override
        public void run() {
            clear();
        }
    };

    private float cellSize = 0f;
    private float hitRadius = 0f;
    private float curX = 0f;
    private float curY = 0f;
    private boolean drawing = false;
    private boolean inputEnabled = true;
    private int visualState = STATE_NORMAL;
    private PatternListener listener;

    public PatternLockView(Context context) {
        super(context);
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setStrokeWidth(dp(4.5f));

        dotPaint.setStyle(Paint.Style.FILL);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(dp(2.2f));

        outerPaint.setStyle(Paint.Style.FILL);
    }

    private float dp(float v) {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()
        );
    }

    public void setPatternListener(PatternListener l) {
        this.listener = l;
    }

    public void setInputEnabled(boolean enabled) {
        this.inputEnabled = enabled;
        if (!enabled && drawing) {
            drawing = false;
            invalidate();
        }
    }

    public void clear() {
        handler.removeCallbacks(autoClearRun);
        selected.clear();
        for (int i = 0; i < 9; i++) {
            used[i] = false;
        }
        drawing = false;
        visualState = STATE_NORMAL;
        invalidate();
    }

    public void showErrorAndClear() {
        handler.removeCallbacks(autoClearRun);
        visualState = STATE_ERROR;
        drawing = false;
        invalidate();
        handler.postDelayed(autoClearRun, 750L);
    }

    public void showSuccess() {
        handler.removeCallbacks(autoClearRun);
        visualState = STATE_SUCCESS;
        drawing = false;
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(autoClearRun);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int def = Math.round(dp(264));
        int w = resolveSize(def, widthMeasureSpec);
        int h = resolveSize(def, heightMeasureSpec);
        int side = Math.min(w, h);
        if (side < Math.round(dp(180))) {
            side = Math.min(def, Math.max(w, Math.round(dp(180))));
        }
        setMeasuredDimension(side, side);
    }

    private void computeGrid(int w, int h) {
        float side = Math.min(w, h);
        float padX = (w - side) / 2f + side * 0.06f;
        float padY = (h - side) / 2f + side * 0.06f;
        float inner = side * 0.88f;
        cellSize = inner / 3f;
        hitRadius = cellSize * 0.39f;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                int idx = r * 3 + c;
                dotX[idx] = padX + c * cellSize + cellSize / 2f;
                dotY[idx] = padY + r * cellSize + cellSize / 2f;
            }
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        computeGrid(w, h);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (cellSize <= 0f) {
            computeGrid(getWidth(), getHeight());
        }

        int accentCol;
        int glowCol;
        if (visualState == STATE_ERROR) {
            accentCol = Color.parseColor("#EF5350");
            glowCol = Color.parseColor("#33EF5350");
        } else if (visualState == STATE_SUCCESS) {
            accentCol = Color.parseColor("#34C769");
            glowCol = Color.parseColor("#3334C769");
        } else {
            accentCol = Color.parseColor("#FF8A2B");
            glowCol = Color.parseColor("#33E67624");
        }

        // Connecting lines
        linePaint.setColor(accentCol);
        for (int i = 0; i < selected.size() - 1; i++) {
            int a = selected.get(i);
            int b = selected.get(i + 1);
            canvas.drawLine(dotX[a], dotY[a], dotX[b], dotY[b], linePaint);
        }
        if (drawing && !selected.isEmpty()) {
            int last = selected.get(selected.size() - 1);
            linePaint.setColor(Color.parseColor("#AAFF8A2B"));
            canvas.drawLine(dotX[last], dotY[last], curX, curY, linePaint);
        }

        // Dots
        float baseDotR = dp(6.5f);
        float activeDotR = dp(8f);
        float ringR = dp(21f);
        float outerIdleR = dp(18f);

        for (int i = 0; i < 9; i++) {
            if (used[i]) {
                outerPaint.setColor(glowCol);
                canvas.drawCircle(dotX[i], dotY[i], ringR, outerPaint);
                ringPaint.setColor(accentCol);
                canvas.drawCircle(dotX[i], dotY[i], ringR, ringPaint);
                dotPaint.setColor(accentCol);
                canvas.drawCircle(dotX[i], dotY[i], activeDotR, dotPaint);
            } else {
                outerPaint.setColor(Color.parseColor("#232833"));
                canvas.drawCircle(dotX[i], dotY[i], outerIdleR, outerPaint);
                ringPaint.setColor(Color.parseColor("#3F485A"));
                canvas.drawCircle(dotX[i], dotY[i], outerIdleR, ringPaint);
                dotPaint.setColor(Color.parseColor("#9AA4B8"));
                canvas.drawCircle(dotX[i], dotY[i], baseDotR, dotPaint);
            }
        }
    }

    private int findHitDot(float x, float y) {
        float r2 = hitRadius * hitRadius;
        for (int i = 0; i < 9; i++) {
            float dx = x - dotX[i];
            float dy = y - dotY[i];
            if (dx * dx + dy * dy <= r2) {
                return i;
            }
        }
        return -1;
    }

    private void addDot(int idx) {
        if (idx < 0 || idx > 8 || used[idx]) return;
        used[idx] = true;
        selected.add(idx);
    }

    private void maybeAddMiddleDot(int from, int to) {
        int r1 = from / 3, c1 = from % 3;
        int r2 = to / 3, c2 = to % 3;
        if (((r1 + r2) % 2 == 0) && ((c1 + c2) % 2 == 0)) {
            int mid = ((r1 + r2) / 2) * 3 + ((c1 + c2) / 2);
            if (mid != from && mid != to && !used[mid]) {
                addDot(mid);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!inputEnabled) return false;
        float x = event.getX();
        float y = event.getY();
        int action = event.getActionMasked();

        if (action == MotionEvent.ACTION_DOWN) {
            if (cellSize <= 0f) computeGrid(getWidth(), getHeight());
            int hit = findHitDot(x, y);
            if (hit < 0) return false;
            handler.removeCallbacks(autoClearRun);
            selected.clear();
            for (int i = 0; i < 9; i++) used[i] = false;
            visualState = STATE_NORMAL;
            drawing = true;
            curX = x;
            curY = y;
            addDot(hit);
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (listener != null) listener.onPatternStart();
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (!drawing) return false;
            curX = x;
            curY = y;
            int hit = findHitDot(x, y);
            if (hit >= 0 && !used[hit]) {
                if (!selected.isEmpty()) {
                    maybeAddMiddleDot(selected.get(selected.size() - 1), hit);
                }
                addDot(hit);
            }
            invalidate();
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (!drawing) return false;
            drawing = false;
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(false);
            }
            invalidate();
            if (!selected.isEmpty() && listener != null) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < selected.size(); i++) {
                    if (i > 0) sb.append("-");
                    sb.append(selected.get(i));
                }
                listener.onPatternComplete(sb.toString());
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
