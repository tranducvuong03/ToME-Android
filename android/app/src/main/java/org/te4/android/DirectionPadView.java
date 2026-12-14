package org.te4.android;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

final class DirectionPadView extends View {
    private static final int SDLK_UP = 1073741906;
    private static final int SDLK_DOWN = 1073741905;
    private static final int SDLK_LEFT = 1073741904;
    private static final int SDLK_RIGHT = 1073741903;
    private static final int SDLK_KP_1 = 1073741913;
    private static final int SDLK_KP_3 = 1073741915;
    private static final int SDLK_KP_7 = 1073741919;
    private static final int SDLK_KP_9 = 1073741921;
    private static final int SDLK_RETURN = 13;

    private static final int NO_KEY = -1;
    private static final int REPEAT_DELAY_MS = 170;
    private static final int POSITION_HOLD_MS = 500;
    private static final String PREFERENCES = "te4_controls";
    private static final String[][] DIRECTIONS = {
            { "↖", "↑", "↗" },
            { "←", "↵", "→" },
            { "↙", "↓", "↘" }
    };
    private static final int[][] KEYCODES = {
            { SDLK_KP_7, SDLK_UP, SDLK_KP_9 },
            { SDLK_LEFT, SDLK_RETURN, SDLK_RIGHT },
            { SDLK_KP_1, SDLK_DOWN, SDLK_KP_3 }
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TE4Activity activity;
    private int activeKeycode = NO_KEY;
    private boolean pointerDown;
    private boolean positioning;
    private float dragOffsetX;
    private float dragOffsetY;

    private final Runnable repeatKey = new Runnable() {
        @Override
        public void run() {
            if (activeKeycode != NO_KEY) {
                activity.sendTouchKey(activeKeycode);
                handler.postDelayed(this, REPEAT_DELAY_MS);
            }
        }
    };

    private final Runnable beginPositioning = new Runnable() {
        @Override
        public void run() {
            if (pointerDown && activeKeycode == SDLK_RETURN) {
                positioning = true;
                invalidate();
            }
        }
    };

    DirectionPadView(TE4Activity context) {
        super(context);
        activity = context;
        setClickable(true);
        setContentDescription(
                "Eight-direction pad; tap center to confirm menus or change level on stairs; hold to move");
    }

    void restorePosition() {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null || parent.getWidth() == 0 || parent.getHeight() == 0) return;

        android.content.SharedPreferences preferences =
                getContext().getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        if (!preferences.contains("pad_x") || !preferences.contains("pad_y")) return;

        int maxX = Math.max(0, parent.getWidth() - getWidth());
        int maxY = Math.max(0, parent.getHeight() - getHeight());
        moveTo(maxX * clampFraction(preferences.getFloat("pad_x", 0f)),
                maxY * clampFraction(preferences.getFloat("pad_y", 1f)));
    }

    private float clampFraction(float fraction) {
        return Math.max(0f, Math.min(1f, fraction));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float cellWidth = getWidth() / 3f;
        float cellHeight = getHeight() / 3f;
        float gap = dp(2);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(dp(24));
        paint.setTypeface(Typeface.DEFAULT_BOLD);

        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int keycode = KEYCODES[row][column];
                if (keycode == NO_KEY) continue;

                float left = column * cellWidth + gap;
                float top = row * cellHeight + gap;
                float right = (column + 1) * cellWidth - gap;
                float bottom = (row + 1) * cellHeight - gap;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(keycode == activeKeycode || (positioning && keycode == SDLK_RETURN)
                        ? 0xCC777777 : 0x88707070);
                canvas.drawRoundRect(left, top, right, bottom, dp(5), dp(5), paint);

                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(dp(1));
                paint.setColor(0x99FFFFFF);
                canvas.drawRoundRect(left, top, right, bottom, dp(5), dp(5), paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                String label = positioning && keycode == SDLK_RETURN
                        ? "MOVE" : DIRECTIONS[row][column];
                paint.setTextSize(positioning && keycode == SDLK_RETURN ? dp(13) : dp(24));
                float textY = (top + bottom) / 2f
                        - (paint.ascent() + paint.descent()) / 2f;
                canvas.drawText(label,
                        (left + right) / 2f, textY, paint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pointerDown = true;
                dragOffsetX = event.getX();
                dragOffsetY = event.getY();
                updateDirection(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (positioning) {
                    moveToScreen(event.getRawX(), event.getRawY());
                    return true;
                }
                updateDirection(event.getX(), event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                if (activeKeycode == SDLK_RETURN && !positioning) {
                    activity.sendTouchKey(SDLK_RETURN);
                }
                if (positioning) savePosition();
                releaseDirection();
                return true;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_UP:
                if (positioning) savePosition();
                releaseDirection();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(repeatKey);
        handler.removeCallbacks(beginPositioning);
        super.onDetachedFromWindow();
    }

    private void updateDirection(float x, float y) {
        if (getWidth() == 0 || getHeight() == 0) return;
        int column = Math.max(0, Math.min(2, (int) (x * 3 / getWidth())));
        int row = Math.max(0, Math.min(2, (int) (y * 3 / getHeight())));
        int nextKeycode = KEYCODES[row][column];
        if (nextKeycode != activeKeycode) {
            handler.removeCallbacks(repeatKey);
            handler.removeCallbacks(beginPositioning);
            activeKeycode = nextKeycode;
            if (activeKeycode == SDLK_RETURN) {
                handler.postDelayed(beginPositioning, POSITION_HOLD_MS);
            } else if (activeKeycode != NO_KEY) {
                activity.sendTouchKey(activeKeycode);
                handler.postDelayed(repeatKey, REPEAT_DELAY_MS);
            }
        }
        invalidate();
    }

    private void releaseDirection() {
        handler.removeCallbacks(repeatKey);
        handler.removeCallbacks(beginPositioning);
        activeKeycode = NO_KEY;
        pointerDown = false;
        positioning = false;
        invalidate();
    }

    private void moveToScreen(float screenX, float screenY) {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null) return;
        int[] parentLocation = new int[2];
        parent.getLocationOnScreen(parentLocation);
        moveTo(screenX - parentLocation[0] - dragOffsetX,
                screenY - parentLocation[1] - dragOffsetY);
    }

    private void moveTo(float x, float y) {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null) return;
        int maxX = Math.max(0, parent.getWidth() - getWidth());
        int maxY = Math.max(0, parent.getHeight() - getHeight());
        int left = Math.max(0, Math.min(maxX, Math.round(x)));
        int top = Math.max(0, Math.min(maxY, Math.round(y)));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) getLayoutParams();
        params.gravity = Gravity.TOP | Gravity.START;
        params.leftMargin = left;
        params.topMargin = top;
        params.rightMargin = 0;
        params.bottomMargin = 0;
        setLayoutParams(params);
    }

    private void savePosition() {
        ViewGroup parent = (ViewGroup) getParent();
        if (parent == null) return;
        int maxX = Math.max(1, parent.getWidth() - getWidth());
        int maxY = Math.max(1, parent.getHeight() - getHeight());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) getLayoutParams();
        boolean saved = getContext().getSharedPreferences(
                PREFERENCES, Context.MODE_PRIVATE).edit()
                .putFloat("pad_x", (float) params.leftMargin / maxX)
                .putFloat("pad_y", (float) params.topMargin / maxY)
                .commit();
        if (!saved) Log.e("TE4", "Could not save direction pad position");
    }

    private float dp(float value) {
        return value * activity.getResources().getDisplayMetrics().density;
    }
}
