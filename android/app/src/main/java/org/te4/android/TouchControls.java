package org.te4.android;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.json.JSONArray;
import org.json.JSONException;

final class TouchControls {
    private static final int MAX_VISIBLE_SHORTCUT_KEYS = 10;
    private static final int SHORTCUT_UTILITY_COUNT = 2;
    private static final int SDLK_SCANCODE_MASK = 1 << 30;
    private static final int SDLK_PAGEUP = SDLK_SCANCODE_MASK | 75;
    private static final int SDLK_PAGEDOWN = SDLK_SCANCODE_MASK | 78;

    private final TE4Activity activity;
    private HorizontalScrollView shortcutBar;
    private LinearLayout shortcutKeys;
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
    private final ArrayList<Shortcut> customShortcuts = new ArrayList<>();
    private Map<String, ShortcutActionBinding> shortcutActionBindings;
    private TextView controlModifier;
    private TextView shiftModifier;
    private boolean controlModifierActive;
    private boolean shiftModifierActive;
    private boolean controlsHidden;
    private boolean virtualKeyboardVisible;
    private int shortcutBarVisibilityBeforeKeyboard;
    private int directionPadVisibilityBeforeKeyboard;
    private int mouseButtonsVisibilityBeforeKeyboard;
    private int lastShortcutLayoutWidth = -1;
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
    }

    void clearTouchModifiers() {
        if (!controlModifierActive && !shiftModifierActive) return;
        controlModifierActive = false;
        shiftModifierActive = false;
        updateModifierControl(controlModifier, false, "CTRL");
        updateModifierControl(shiftModifier, false, "SHIFT");
        activity.setTouchModifiers(false, false);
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
        loadCustomShortcuts();

        int height = dp(44);
        shortcutBar = new HorizontalScrollView(activity);
        shortcutBar.setHorizontalScrollBarEnabled(false);
        shortcutBar.setBackgroundColor(0x66202020);

        shortcutKeys = new LinearLayout(activity);
        shortcutKeys.setGravity(Gravity.CENTER_VERTICAL);
        shortcutKeys.setOrientation(LinearLayout.HORIZONTAL);
        shortcutBar.addView(shortcutKeys, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        renderCustomShortcuts();

        FrameLayout.LayoutParams barLayout = new FrameLayout.LayoutParams(
                getShortcutBarWidth(), height, Gravity.BOTTOM | Gravity.END);
        barLayout.leftMargin = dp(146);
        barLayout.rightMargin = dp(4);
        barLayout.bottomMargin = dp(5);
        activity.addContentView(shortcutBar, barLayout);
        restoreOverlayWhenLaidOut(shortcutBar, "shortcut_bar", false);
        attachDragHandle(shortcutBar, shortcutBar, "shortcut_bar", false, true);
        shortcutBar.setContentDescription(
                "Shortcut bar; swipe horizontally to scroll; hold a built-in key to move the bar");
        final View contentRoot = activity.findViewById(android.R.id.content);
        contentRoot.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (right - left != lastShortcutLayoutWidth) {
                    lastShortcutLayoutWidth = right - left;
                    renderCustomShortcuts();
                }
            }
        });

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
                shortcutBar.setVisibility(shortcutBar.getVisibility() == View.VISIBLE
                        ? View.GONE : View.VISIBLE);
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

    private void addControl(LinearLayout row, String label, final int keycode, boolean keyboard) {
        TextView control = makeControl(label);
        if (keyboard) {
            control.setTextSize(20);
            control.setContentDescription("Toggle built-in PC keyboard");
        }
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), dp(38));
        params.setMargins(dp(2), 0, dp(2), 0);
        row.addView(control, params);
        control.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (keyboard) {
                    setVirtualKeyboardVisible(!virtualKeyboardVisible);
                } else {
                    activity.sendTouchKey(keycode);
                }
            }
        });
        Runnable showAction = null;
        if (!keyboard && keycode >= 0) {
            final Shortcut shortcut = new Shortcut(label, keycode);
            control.setContentDescription(
                    "Send " + label + "; hold to view its game action; cannot be deleted");
            showAction = new Runnable() {
                @Override
                public void run() {
                    showShortcutInfo(shortcut, false);
                }
            };
        }
        attachDragHandle(control, shortcutBar, "shortcut_bar", false, true, showAction);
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

    private void addModifierControl(LinearLayout row, String label, final boolean isControl) {
        final TextView control = makeControl(label);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), dp(38));
        params.setMargins(dp(2), 0, dp(2), 0);
        row.addView(control, params);
        if (isControl) controlModifier = control;
        else shiftModifier = control;
        control.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (isControl) controlModifierActive = !controlModifierActive;
                else shiftModifierActive = !shiftModifierActive;
                activity.setTouchModifiers(controlModifierActive, shiftModifierActive);
                updateModifierControl(control, isControl
                        ? controlModifierActive : shiftModifierActive, isControl ? "CTRL" : "SHIFT");
            }
        });
        attachDragHandle(control, shortcutBar, "shortcut_bar", false, true);
        updateModifierControl(control, isControl
                ? controlModifierActive : shiftModifierActive, label);
    }

    private void updateModifierControl(TextView control, boolean active, String label) {
        if (control == null) return;
        control.setActivated(active);
        control.setBackgroundColor(active ? 0xFF365C84 : 0x99525252);
        control.setContentDescription(active
                ? label + " modifier active; tap again to turn it off"
                : "Toggle " + label + " modifier; tap again to turn it off");
    }

    private void renderCustomShortcuts() {
        shortcutKeys.removeAllViews();
        addControl(shortcutKeys, "⌨", 0, true);
        addAddShortcutControl();
        addControl(shortcutKeys, "ESC", 27, false);
        addControl(shortcutKeys, "TAB", 9, false);
        addControl(shortcutKeys, "g", 'g', false);
        addControl(shortcutKeys, "i", 'i', false);
        addControl(shortcutKeys, "p", 'p', false);
        addControl(shortcutKeys, "r", 'r', false);
        addControl(shortcutKeys, "PGUP", SDLK_PAGEUP, false);
        addControl(shortcutKeys, "PGDN", SDLK_PAGEDOWN, false);
        addModifierControl(shortcutKeys, "CTRL", true);
        addModifierControl(shortcutKeys, "SHIFT", false);

        for (final Shortcut shortcut : customShortcuts) {
            TextView control = makeControl(shortcut.label);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(getShortcutButtonWidth(), dp(38));
            params.setMargins(dp(2), 0, dp(2), 0);
            shortcutKeys.addView(control, params);
            control.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    activity.sendTouchKey(shortcut.keycode);
                }
            });
            control.setContentDescription(
                    "Shortcut " + shortcut.label + "; hold to view its game action or delete it");
            control.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View view) {
                    showShortcutInfo(shortcut);
                    return true;
                }
            });
        }

        updateShortcutBarWidth();
    }

    private void addAddShortcutControl() {
        TextView add = makeControl("+");
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), dp(38));
        params.setMargins(dp(2), 0, dp(2), 0);
        shortcutKeys.addView(add, params);
        add.setContentDescription("Add a keyboard shortcut");
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                showAddShortcutDialog();
            }
        });
    }

    private int getShortcutBarWidth() {
        int keyCount = Math.min(MAX_VISIBLE_SHORTCUT_KEYS,
                Math.max(0, shortcutKeys.getChildCount() - SHORTCUT_UTILITY_COUNT));
        int visibleControls = Math.min(shortcutKeys.getChildCount(),
                SHORTCUT_UTILITY_COUNT + keyCount);
        int width = 0;
        for (int i = 0; i < visibleControls; i++) {
            View child = shortcutKeys.getChildAt(i);
            LinearLayout.LayoutParams params =
                    (LinearLayout.LayoutParams) child.getLayoutParams();
            width += params.width + params.leftMargin + params.rightMargin;
        }
        int availableWidth = getAvailableShortcutBarWidth();
        return Math.min(width, availableWidth);
    }

    private int getAvailableShortcutBarWidth() {
        View contentRoot = activity.findViewById(android.R.id.content);
        int screenWidth = contentRoot != null && contentRoot.getWidth() > 0
                ? contentRoot.getWidth() : activity.getResources().getDisplayMetrics().widthPixels;
        return Math.max(dp(120), screenWidth - dp(150));
    }

    private int getShortcutButtonWidth() {
        int totalControls = SHORTCUT_UTILITY_COUNT + MAX_VISIBLE_SHORTCUT_KEYS;
        int totalMargins = dp(totalControls * 4);
        int width = (getAvailableShortcutBarWidth() - totalMargins) / totalControls;
        return Math.min(dp(46), Math.max(dp(32), width));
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

    private void updateShortcutBarWidth() {
        if (shortcutBar == null) return;
        ViewGroup.LayoutParams current = shortcutBar.getLayoutParams();
        if (!(current instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) current;
        int width = getShortcutBarWidth();
        if (params.width != width) {
            params.width = width;
            shortcutBar.setLayoutParams(params);
        }
    }

    private void attachDragHandle(View handle, View target, String preferenceKey,
            boolean expandToRight, boolean allowParentScroll) {
        attachDragHandle(handle, target, preferenceKey, expandToRight,
                allowParentScroll, null);
    }

    private void attachDragHandle(View handle, View target, String preferenceKey,
            boolean expandToRight, boolean allowParentScroll, Runnable longPressAction) {
        handle.setOnTouchListener(
                new OverlayDragListener(
                        handle, target, preferenceKey, expandToRight,
                        allowParentScroll, longPressAction));
    }

    private void restoreOverlayWhenLaidOut(final View target, final String preferenceKey,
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

    private void showAddShortcutDialog() {
        final EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setHint("Type one key");

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Add shortcut")
                .setMessage("Type a key using your phone keyboard")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface ignored) {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View view) {
                                String value = input.getText().toString();
                                if (value.codePointCount(0, value.length()) != 1) {
                                    input.setError("Enter exactly one key");
                                    return;
                                }
                                int keycode = value.codePointAt(0);
                                if (Character.isISOControl(keycode)) {
                                    input.setError("That key cannot be saved");
                                    return;
                                }
                                for (Shortcut shortcut : customShortcuts) {
                                    if (shortcut.keycode == keycode) {
                                        Toast.makeText(activity, "Shortcut already exists",
                                                Toast.LENGTH_SHORT).show();
                                        return;
                                    }
                                }
                                Shortcut shortcut = new Shortcut(shortcutLabel(keycode), keycode);
                                customShortcuts.add(shortcut);
                                if (!saveCustomShortcuts()) {
                                    customShortcuts.remove(shortcut);
                                    Toast.makeText(activity, "Could not save shortcut",
                                            Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                renderCustomShortcuts();
                                dialog.dismiss();
                            }
                        });
                input.requestFocus();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setSoftInputMode(
                            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                }
            }
        });
        dialog.show();
    }

    private void showShortcutInfo(final Shortcut shortcut) {
        showShortcutInfo(shortcut, true);
    }

    private void showShortcutInfo(final Shortcut shortcut, boolean allowDelete) {
        String action;
        try {
            action = findShortcutActions(shortcut.keycode);
        } catch (IOException e) {
            Log.e("TE4", "Could not read the game's key bindings", e);
            action = null;
        }

        String message;
        if (action == null) {
            message = "Could not read the game's key bindings.";
        } else if (action.isEmpty()) {
            message = "No action is assigned to this key in the game's Key bindings.";
        } else {
            message = "Assigned action(s): " + action;
        }

        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle("Shortcut " + shortcut.label)
                .setMessage(message)
                .setNegativeButton("Close", null);
        if (allowDelete) {
            dialog.setPositiveButton("Delete shortcut", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        deleteShortcut(shortcut);
                    }
                });
        }
        dialog.show();
    }

    private void deleteShortcut(Shortcut shortcut) {
        int index = customShortcuts.indexOf(shortcut);
        customShortcuts.remove(shortcut);
        if (!saveCustomShortcuts()) {
            customShortcuts.add(index, shortcut);
            Toast.makeText(activity, "Could not save changes", Toast.LENGTH_SHORT).show();
        }
        renderCustomShortcuts();
    }

    private String findShortcutActions(int keycode) throws IOException {
        if (shortcutActionBindings == null) {
            shortcutActionBindings = loadShortcutActionBindings();
        }

        Map<String, List<String>> remappedBindings = loadRemappedKeyBindings();
        LinkedHashSet<String> actions = new LinkedHashSet<>();
        for (Map.Entry<String, ShortcutActionBinding> entry
                : shortcutActionBindings.entrySet()) {
            ShortcutActionBinding action = entry.getValue();
            List<String> bindings = remappedBindings.containsKey(entry.getKey())
                    ? remappedBindings.get(entry.getKey()) : action.defaultBindings;
            for (String binding : bindings) {
                if (isShortcutBinding(binding, keycode)) {
                    actions.add(action.name);
                    break;
                }
            }
        }

        StringBuilder description = new StringBuilder();
        for (String action : actions) {
            if (description.length() > 0) description.append(", ");
            description.append(action);
        }
        return description.toString();
    }

    private Map<String, ShortcutActionBinding> loadShortcutActionBindings()
            throws IOException {
        Map<String, ShortcutActionBinding> actions = new HashMap<>();
        readKeyBindingArchive(new File(activity.getFilesDir(), "game/engines/te4-1.7.6.teae"),
                actions);
        readKeyBindingArchive(new File(activity.getFilesDir(), "game/modules/tome-1.7.6.team"),
                actions);
        readKeyBindingArchive(new File(activity.getFilesDir(),
                "game/addons/tome-android-port.teaa"), actions);
        return actions;
    }

    private void readKeyBindingArchive(File archiveFile,
            Map<String, ShortcutActionBinding> actions) throws IOException {
        Pattern actionPattern = Pattern.compile("(?ms)^defineAction\\s*\\{(.*?)^\\}");
        Pattern typePattern = Pattern.compile("(?m)^\\s*type\\s*=\\s*\"([^\"]+)\"");
        Pattern namePattern = Pattern.compile("(?m)^\\s*name\\s*=\\s*(?:_t)?\"([^\"]+)\"");
        Pattern defaultsPattern = Pattern.compile("(?s)\\bdefault\\s*=\\s*\\{([^}]*)\\}");
        Pattern quotedValuePattern = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");

        try (ZipFile archive = new ZipFile(archiveFile)) {
            Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()
                        || !entry.getName().matches(
                                "(?:overload/)?data/keybinds/[^/]+\\.lua")) {
                    continue;
                }

                String source = readUtf8(archive.getInputStream(entry));
                Matcher actionMatcher = actionPattern.matcher(source);
                while (actionMatcher.find()) {
                    String definition = actionMatcher.group(1);
                    Matcher typeMatcher = typePattern.matcher(definition);
                    Matcher nameMatcher = namePattern.matcher(definition);
                    Matcher defaultsMatcher = defaultsPattern.matcher(definition);
                    if (!typeMatcher.find() || !nameMatcher.find()
                            || !defaultsMatcher.find()) {
                        continue;
                    }

                    List<String> defaults = new ArrayList<>();
                    Matcher valueMatcher = quotedValuePattern.matcher(defaultsMatcher.group(1));
                    while (valueMatcher.find()) defaults.add(valueMatcher.group(1));
                    actions.put(typeMatcher.group(1),
                            new ShortcutActionBinding(nameMatcher.group(1), defaults));
                }
            }
        }
    }

    private String readUtf8(InputStream input) throws IOException {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, java.nio.charset.StandardCharsets.UTF_8))) {
            StringBuilder contents = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) {
                contents.append(buffer, 0, count);
            }
            return contents.toString();
        }
    }

    private Map<String, List<String>> loadRemappedKeyBindings() throws IOException {
        Map<String, List<String>> remappedBindings = new HashMap<>();
        File remapFile = new File(activity.getFilesDir(), ".t-engine/4.0/tome/keybinds2.cfg");
        if (!remapFile.isFile()) return remappedBindings;

        Pattern remapPattern = Pattern.compile("^\\s*([A-Za-z0-9_]+)\\s*=\\s*\\{([^}]*)\\}");
        Pattern quotedValuePattern = Pattern.compile("\"((?:\\\\.|[^\"\\\\])*)\"");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new FileInputStream(remapFile), java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                Matcher remapMatcher = remapPattern.matcher(line);
                if (!remapMatcher.find()) continue;

                List<String> bindings = new ArrayList<>();
                Matcher valueMatcher = quotedValuePattern.matcher(remapMatcher.group(2));
                while (valueMatcher.find()) bindings.add(valueMatcher.group(1));
                remappedBindings.put(remapMatcher.group(1), bindings);
            }
        }
        return remappedBindings;
    }

    private boolean isShortcutBinding(String binding, int keycode) {
        if (keycode == '<' && (binding.equals("sym:54:false:true:false:false")
                || binding.equals("sym:_COMMA:false:true:false:false")
                || binding.equals("sym:=44:false:true:false:false"))) return true;
        if (keycode == '>' && (binding.equals("sym:55:false:true:false:false")
                || binding.equals("sym:_PERIOD:false:true:false:false")
                || binding.equals("sym:=46:false:true:false:false"))) return true;

        String key = null;
        if (binding.startsWith("sym:=")) {
            if (!binding.endsWith(":false:false:false:false")) return false;
            key = binding.substring(5, binding.indexOf(':', 5));
        } else if (binding.startsWith("sym:")) {
            if (!binding.endsWith(":false:false:false:false")) return false;
            key = binding.substring(4, binding.indexOf(':', 4));
        } else if (binding.startsWith("uni:")) {
            key = binding.substring(4);
        }
        return key != null && key.codePointCount(0, key.length()) == 1
                && key.codePointAt(0) == keycode;
    }

    private void loadCustomShortcuts() {
        String saved = activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE)
                .getString("shortcuts", "[]");
        try {
            JSONArray shortcuts = new JSONArray(saved);
            for (int i = 0; i < shortcuts.length(); i++) {
                int keycode = shortcuts.getInt(i);
                if (Character.isValidCodePoint(keycode) && !Character.isISOControl(keycode)) {
                    String label = shortcutLabel(keycode);
                    customShortcuts.add(new Shortcut(label, keycode));
                }
            }
        } catch (JSONException e) {
            Log.e("TE4", "Could not load saved keyboard shortcuts", e);
        }
    }

    private String shortcutLabel(int keycode) {
        return keycode == ' ' ? "SPC" : new String(Character.toChars(keycode));
    }

    private boolean saveCustomShortcuts() {
        JSONArray shortcuts = new JSONArray();
        for (Shortcut shortcut : customShortcuts) {
            shortcuts.put(shortcut.keycode);
        }
        if (!activity.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putString("shortcuts", shortcuts.toString()).commit()) {
            Log.e("TE4", "Could not save keyboard shortcuts");
            return false;
        }
        return true;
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

    private static final class Shortcut {
        final String label;
        final int keycode;

        Shortcut(String label, int keycode) {
            this.label = label;
            this.keycode = keycode;
        }
    }

    private static final class ShortcutActionBinding {
        final String name;
        final List<String> defaultBindings;

        ShortcutActionBinding(String name, List<String> defaultBindings) {
            this.name = name;
            this.defaultBindings = defaultBindings;
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
