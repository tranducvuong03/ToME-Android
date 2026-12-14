package org.te4.android;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

final class TouchControls {
    private final TE4Activity activity;
    private HorizontalScrollView shortcutBar;
    private TouchShortcutBarController shortcutBarController;
    private LinearLayout mouseButtons;
    private LinearLayout controlToolbar;
    private LinearLayout controlToolbarButtons;
    private DirectionPadView directionPad;
    private View barToggle;
    private View padToggle;
    private View mouseToggle;
    private View controlToolbarToggle;
    private View addonsButton;
    private View saveButton;
    private VirtualKeyboardView virtualKeyboard;
    private boolean controlsHidden;
    private boolean virtualKeyboardVisible;
    private int shortcutBarVisibilityBeforeKeyboard;
    private int directionPadVisibilityBeforeKeyboard;
    private int mouseButtonsVisibilityBeforeKeyboard;
    private final Map<View, Integer> visibilityBeforeHide = new HashMap<>();

    TouchControls(TE4Activity activity) {
        this.activity = activity;
    }

    void toggleHidden() {
        View[] controls = {
            shortcutBar, directionPad, mouseButtons, controlToolbar, saveButton, addonsButton,
            virtualKeyboard
        };
        if (!controlsHidden) {
            for (View control : controls) {
                if (control == null) continue;
                visibilityBeforeHide.put(control, control.getVisibility());
                control.setVisibility(View.GONE);
            }
            controlsHidden = true;
            return;
        }

        controlsHidden = false;
        for (View control : controls) {
            if (control == null) continue;
            Integer visibility = visibilityBeforeHide.remove(control);
            if (visibility != null) control.setVisibility(visibility);
        }
        if (shortcutBar.getVisibility() == View.VISIBLE && shortcutBarController != null) {
            shortcutBarController.refresh();
        }
    }

    void clearTouchModifiers() {
        if (shortcutBarController != null) shortcutBarController.clearTouchModifiers();
    }

    void bringShortcutBarToFront() {
        if (shortcutBarController != null) shortcutBarController.bringShortcutBarToFront();
    }

    void setUtilityButtonsVisible(boolean visible) {
        int visibility = visible ? View.VISIBLE : View.GONE;
        setTouchControlVisibility(addonsButton, visibility);
        setTouchControlVisibility(saveButton, visibility);
    }

    private void setTouchControlVisibility(View control, int visibility) {
        if (control == null) return;
        if (controlsHidden && visibilityBeforeHide.containsKey(control)) {
            visibilityBeforeHide.put(control, visibility);
            control.setVisibility(View.GONE);
        } else {
            control.setVisibility(visibility);
        }
    }

    void create() {
        int height = dp(44);
        shortcutBarController = new TouchShortcutBarController(activity, this,
                new Runnable() {
                    @Override
                    public void run() {
                        setVirtualKeyboardVisible(false);
                        activity.setTouchTextInput(true);
                        activity.showGameTextInput();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        activity.hideGameTextInput();
                        setVirtualKeyboardVisible(true);
                    }
                });
        shortcutBar = shortcutBarController.create();

        directionPad = new DirectionPadView(activity);
        directionPad.setVisibility(activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE)
                .getBoolean("direction_pad_visible", true) ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams directionPadLayout = new FrameLayout.LayoutParams(
                dp(144), dp(144), Gravity.BOTTOM | Gravity.START);
        directionPadLayout.leftMargin = dp(5);
        directionPadLayout.bottomMargin = dp(3);
        activity.addContentView(directionPad, directionPadLayout);
        directionPad.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (directionPad.getWidth() > 0 && directionPad.getHeight() > 0) {
                    directionPad.removeOnLayoutChangeListener(this);
                    directionPad.restorePosition();
                }
            }
        });

        mouseButtons = new LinearLayout(activity);
        mouseButtons.setGravity(Gravity.CENTER_VERTICAL);
        mouseButtons.setOrientation(LinearLayout.HORIZONTAL);
        mouseButtons.setBackgroundColor(0x66202020);
        mouseButtons.setContentDescription("Separate left and right mouse buttons");
        addMouseButton("LEFT", true);
        addMouseButton("RIGHT", false);
        mouseButtons.setVisibility(activity.getSharedPreferences(
                "te4_controls", Context.MODE_PRIVATE)
                .getBoolean("mouse_buttons_visible", true) ? View.VISIBLE : View.GONE);
        FrameLayout.LayoutParams mouseButtonsLayout = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, height, Gravity.BOTTOM | Gravity.START);
        mouseButtonsLayout.leftMargin = dp(150);
        mouseButtonsLayout.bottomMargin = dp(150);
        activity.addContentView(mouseButtons, mouseButtonsLayout);
        restoreOverlayWhenLaidOut(mouseButtons, "mouse_buttons", false);

        barToggle = makeControl("BAR");
        barToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean visible = shortcutBar.getVisibility() != View.VISIBLE;
                shortcutBar.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (visible) shortcutBarController.refresh();
            }
        });
        barToggle.setContentDescription("Show or hide the shortcut bar");

        padToggle = makeControl("PAD");
        padToggle.setContentDescription(
                "Show or hide the eight-direction pad");
        padToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean visible = directionPad.getVisibility() != View.VISIBLE;
                directionPad.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (!activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                        .putBoolean("direction_pad_visible", visible).commit()) {
                    Log.e("TE4", "Could not save direction pad visibility");
                }
            }
        });

        mouseToggle = makeControl("MOUSE");
        mouseToggle.setContentDescription("Show or hide both mouse buttons");
        mouseToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean visible = mouseButtons.getVisibility() != View.VISIBLE;
                mouseButtons.setVisibility(visible ? View.VISIBLE : View.GONE);
                if (!activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                        .putBoolean("mouse_buttons_visible", visible).commit()) {
                    Log.e("TE4", "Could not save mouse button visibility");
                }
            }
        });

        controlToolbarButtons = new LinearLayout(activity);
        controlToolbarButtons.setGravity(Gravity.CENTER_VERTICAL);
        controlToolbarButtons.setOrientation(LinearLayout.HORIZONTAL);
        controlToolbarButtons.setContentDescription("Touch-control toolbar buttons");
        controlToolbarButtons.addView(barToggle, new LinearLayout.LayoutParams(dp(56), height));
        controlToolbarButtons.addView(padToggle, new LinearLayout.LayoutParams(dp(56), height));
        controlToolbarButtons.addView(mouseToggle, new LinearLayout.LayoutParams(dp(76), height));
        controlToolbarButtons.addView(shortcutBarController.createKeyboardControl(),
                new LinearLayout.LayoutParams(dp(64), height));
        controlToolbarButtons.setVisibility(activity.getSharedPreferences(
                "te4_controls", Context.MODE_PRIVATE)
                .getBoolean("control_toolbar_expanded", false) ? View.VISIBLE : View.GONE);

        controlToolbar = new LinearLayout(activity);
        controlToolbar.setGravity(Gravity.CENTER_VERTICAL);
        controlToolbar.setOrientation(LinearLayout.HORIZONTAL);
        controlToolbar.setBackgroundColor(0x66202020);
        controlToolbarToggle = makeControl("TOOLS");
        controlToolbarToggle.setContentDescription("Expand or collapse the touch-control toolbar");
        controlToolbarToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                boolean expanded = controlToolbarButtons.getVisibility() != View.VISIBLE;
                controlToolbarButtons.setVisibility(expanded ? View.VISIBLE : View.GONE);
                if (!activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                        .putBoolean("control_toolbar_expanded", expanded).commit()) {
                    Log.e("TE4", "Could not save touch-control toolbar state");
                }
                keepControlToolbarOnScreen();
            }
        });
        controlToolbar.addView(controlToolbarToggle,
                new LinearLayout.LayoutParams(dp(64), height));
        controlToolbar.addView(controlToolbarButtons,
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams toolbarLayout = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, height, Gravity.TOP | Gravity.START);
        activity.addContentView(controlToolbar, toolbarLayout);
        restoreOverlayWhenLaidOut(controlToolbar, "bar_toggle", false);
        attachDragHandle(controlToolbarToggle, controlToolbar, "bar_toggle", false, false);

        saveButton = makeControl("SAVE");
        saveButton.setContentDescription(
                "Show the game save folder and import or back up saves");
        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                activity.showSaveManager();
            }
        });
        FrameLayout.LayoutParams saveButtonLayout = new FrameLayout.LayoutParams(
                dp(72), height, Gravity.TOP | Gravity.END);
        saveButtonLayout.rightMargin = dp(100);
        saveButtonLayout.topMargin = dp(6);
        activity.addContentView(saveButton, saveButtonLayout);

        addonsButton = makeControl("ADDONS");
        addonsButton.setContentDescription("Open the add-ons folder and import DLC or add-ons");
        addonsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                activity.showAddonsManager();
            }
        });
        FrameLayout.LayoutParams addonsButtonLayout = new FrameLayout.LayoutParams(
                dp(88), height, Gravity.TOP | Gravity.END);
        addonsButtonLayout.rightMargin = dp(6);
        addonsButtonLayout.topMargin = dp(6);
        activity.addContentView(addonsButton, addonsButtonLayout);
        setUtilityButtonsVisible(false);

        virtualKeyboard = new VirtualKeyboardView(activity, new Runnable() {
            @Override
            public void run() {
                setVirtualKeyboardVisible(false);
            }
        });
        virtualKeyboard.setVisibility(View.GONE);
        FrameLayout.LayoutParams virtualKeyboardLayout = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        virtualKeyboardLayout.leftMargin = dp(4);
        virtualKeyboardLayout.rightMargin = dp(4);
        virtualKeyboardLayout.bottomMargin = dp(50);
        activity.addContentView(virtualKeyboard, virtualKeyboardLayout);

    }

    private void addMouseButton(String label, final boolean leftClick) {
        final TextView control = makeControl(label);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(58), dp(40));
        params.setMargins(dp(2), 0, dp(2), 0);
        mouseButtons.addView(control, params);
        control.setContentDescription(leftClick
                ? "Send a left mouse click; hold and drag to move both mouse buttons"
                : "Send a right mouse click; hold and drag to move both mouse buttons");
        control.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (leftClick) activity.sendTouchLeftClick();
                else activity.sendTouchRightClick();
            }
        });
        attachDragHandle(control, mouseButtons, "mouse_buttons", false, false);
    }

    private void setVirtualKeyboardVisible(boolean visible) {
        if (virtualKeyboardVisible == visible) return;
        virtualKeyboardVisible = visible;
        if (visible) {
            shortcutBarVisibilityBeforeKeyboard = shortcutBar.getVisibility();
            directionPadVisibilityBeforeKeyboard = directionPad.getVisibility();
            mouseButtonsVisibilityBeforeKeyboard = mouseButtons.getVisibility();
            shortcutBar.setVisibility(View.GONE);
            directionPad.setVisibility(View.GONE);
            mouseButtons.setVisibility(View.GONE);
            virtualKeyboard.setVisibility(View.VISIBLE);
            return;
        }

        virtualKeyboard.setVisibility(View.GONE);
        if (controlsHidden) return;
        shortcutBar.setVisibility(shortcutBarVisibilityBeforeKeyboard);
        directionPad.setVisibility(directionPadVisibilityBeforeKeyboard);
        mouseButtons.setVisibility(mouseButtonsVisibilityBeforeKeyboard);
    }

    private void keepControlToolbarOnScreen() {
        controlToolbar.post(new Runnable() {
            @Override
            public void run() {
                ViewGroup parent = (ViewGroup) controlToolbar.getParent();
                if (!(parent instanceof FrameLayout)) return;
                FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) controlToolbar.getLayoutParams();
                moveOverlay(controlToolbar, params.leftMargin, params.topMargin, false);
            }
        });
    }

    void attachDragHandle(View handle, View target, String preferenceKey,
            boolean expandToRight, boolean allowParentScroll) {
        attachDragHandle(handle, target, preferenceKey, expandToRight,
                allowParentScroll, null);
    }

    void attachDragHandle(View handle, View target, String preferenceKey,
            boolean expandToRight, boolean allowParentScroll, Runnable longPressAction) {
        handle.setOnTouchListener(
                new OverlayDragListener(
                        handle, target, preferenceKey, expandToRight,
                        allowParentScroll, longPressAction));
    }

    void restoreOverlayWhenLaidOut(final View target, final String preferenceKey,
            final boolean expandToRight) {
        target.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (target.getWidth() > 0 && target.getHeight() > 0) {
                    target.removeOnLayoutChangeListener(this);
                    restoreOverlayPosition(target, preferenceKey, expandToRight);
                }
            }
        });
    }

    private void restoreOverlayPosition(View target, String preferenceKey, boolean expandToRight) {
        ViewGroup parent = (ViewGroup) target.getParent();
        if (!(parent instanceof FrameLayout) || parent.getWidth() == 0 || parent.getHeight() == 0) {
            return;
        }

        android.content.SharedPreferences preferences =
                activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE);
        String xKey = preferenceKey + "_x";
        String yKey = preferenceKey + "_y";
        if (!preferences.contains(xKey) || !preferences.contains(yKey)) return;

        int maxX = getOverlayMaxX(target, parent, expandToRight);
        int maxY = Math.max(0, parent.getHeight() - target.getHeight());
        float xFraction = Math.max(0f, Math.min(1f, preferences.getFloat(xKey, 0f)));
        float yFraction = Math.max(0f, Math.min(1f, preferences.getFloat(yKey, 0f)));
        moveOverlay(target, maxX * xFraction, maxY * yFraction, expandToRight);
    }

    private int getOverlayMaxX(View target, ViewGroup parent, boolean expandToRight) {
        if (expandToRight) return Math.max(0, parent.getWidth() - dp(124));
        if (target == controlToolbar) {
            int expandedWidth = dp(64 + 56 + 56 + 76);
            return Math.max(0, parent.getWidth() - Math.max(target.getWidth(), expandedWidth));
        }
        return Math.max(0, parent.getWidth() - target.getWidth());
    }

    private void moveOverlay(View target, float x, float y, boolean expandToRight) {
        ViewGroup parent = (ViewGroup) target.getParent();
        if (!(parent instanceof FrameLayout)) return;

        int maxX = getOverlayMaxX(target, parent, expandToRight);
        int maxY = Math.max(0, parent.getHeight() - target.getHeight());
        int left = Math.max(0, Math.min(maxX, Math.round(x)));
        int top = Math.max(0, Math.min(maxY, Math.round(y)));
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) target.getLayoutParams();
        params.gravity = Gravity.TOP | Gravity.START;
        params.leftMargin = left;
        params.topMargin = top;
        params.bottomMargin = 0;
        if (expandToRight) {
            params.width = Math.max(dp(120), parent.getWidth() - left - dp(4));
            params.rightMargin = dp(4);
        } else {
            params.rightMargin = 0;
        }
        target.setLayoutParams(params);
    }

    private void saveOverlayPosition(View target, String preferenceKey, boolean expandToRight) {
        ViewGroup parent = (ViewGroup) target.getParent();
        if (!(parent instanceof FrameLayout)) return;

        int maxX = Math.max(1, getOverlayMaxX(target, parent, expandToRight));
        int maxY = Math.max(1, parent.getHeight() - target.getHeight());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) target.getLayoutParams();
        boolean saved = activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putFloat(preferenceKey + "_x", (float) params.leftMargin / maxX)
                .putFloat(preferenceKey + "_y", (float) params.topMargin / maxY)
                .commit();
        if (!saved) Log.e("TE4", "Could not save " + preferenceKey + " position");
    }

    private final class OverlayDragListener implements View.OnTouchListener {
        private final View handle;
        private final View target;
        private final String preferenceKey;
        private final boolean expandToRight;
        private final boolean allowParentScroll;
        private final Runnable longPressAction;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private boolean pointerDown;
        private boolean longPressReached;
        private boolean dragging;
        private float dragOffsetX;
        private float dragOffsetY;

        private final Runnable startDragging = new Runnable() {
            @Override
            public void run() {
                if (pointerDown && handle.getParent() != null) {
                    longPressReached = true;
                    handle.getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
        };

        OverlayDragListener(View handle, View target, String preferenceKey,
                boolean expandToRight, boolean allowParentScroll, Runnable longPressAction) {
            this.handle = handle;
            this.target = target;
            this.preferenceKey = preferenceKey;
            this.expandToRight = expandToRight;
            this.allowParentScroll = allowParentScroll;
            this.longPressAction = longPressAction;
        }

        @Override
        public boolean onTouch(View handle, MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    int[] location = new int[2];
                    target.getLocationOnScreen(location);
                    dragOffsetX = event.getRawX() - location[0];
                    dragOffsetY = event.getRawY() - location[1];
                    pointerDown = true;
                    longPressReached = false;
                    dragging = false;
                    handler.postDelayed(startDragging, ViewConfiguration.getLongPressTimeout());
                    return !allowParentScroll;
                case MotionEvent.ACTION_MOVE:
                    if (longPressReached) {
                        dragging = true;
                        int[] parentLocation = new int[2];
                        ViewGroup parent = (ViewGroup) target.getParent();
                        if (parent == null) return true;
                        parent.getLocationOnScreen(parentLocation);
                        moveOverlay(target,
                                event.getRawX() - parentLocation[0] - dragOffsetX,
                                event.getRawY() - parentLocation[1] - dragOffsetY,
                                expandToRight);
                        return true;
                    }
                    return !allowParentScroll;
                case MotionEvent.ACTION_UP: {
                    handler.removeCallbacks(startDragging);
                    if (dragging) {
                        saveOverlayPosition(target, preferenceKey, expandToRight);
                    } else if (!longPressReached && !allowParentScroll) {
                        handle.performClick();
                    }
                    boolean showInfo = longPressReached && !dragging
                            && longPressAction != null;
                    boolean consume = !allowParentScroll || longPressReached || dragging;
                    reset();
                    if (showInfo) longPressAction.run();
                    return consume;
                }
                case MotionEvent.ACTION_CANCEL: {
                    handler.removeCallbacks(startDragging);
                    if (dragging) saveOverlayPosition(target, preferenceKey, expandToRight);
                    boolean consumeCancel = !allowParentScroll || longPressReached || dragging;
                    reset();
                    return consumeCancel;
                }
                default:
                    return !allowParentScroll;
            }
        }

        private void reset() {
            if (handle.getParent() != null) {
                handle.getParent().requestDisallowInterceptTouchEvent(false);
            }
            pointerDown = false;
            longPressReached = false;
            dragging = false;
        }
    }

    TextView makeControl(String label) {
        TextView control = new TextView(activity);
        control.setText(label);
        control.setTextColor(Color.WHITE);
        control.setTextSize(13);
        control.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        control.setGravity(Gravity.CENTER);
        control.setBackgroundColor(0x99525252);
        control.setClickable(true);
        control.setFocusable(true);
        return control;
    }

    int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
