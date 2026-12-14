package org.te4.android;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;

final class TouchShortcutBarController {
    private static final int MAX_VISIBLE_SHORTCUT_KEYS = 8;
    private static final int SHORTCUT_UTILITY_COUNT = 2;
    private static final String PREFERENCES = "te4_controls";
    private static final String KEYBOARD_TYPE_PREFERENCE = "keyboard_type";
    private static final String KEYBOARD_TYPE_PHONE = "phone";
    private static final String KEYBOARD_TYPE_PC = "pc";
    private static final int SDLK_SCANCODE_MASK = 1 << 30;
    private static final int SDLK_PAGEUP = SDLK_SCANCODE_MASK | 75;
    private static final int SDLK_PAGEDOWN = SDLK_SCANCODE_MASK | 78;

    private final TE4Activity activity;
    private final TouchControls controls;
    private final Runnable openPhoneKeyboard;
    private final Runnable openPcKeyboard;
    private final ArrayList<Shortcut> customShortcuts = new ArrayList<>();
    private final ShortcutActionLookup shortcutActionLookup;
    private HorizontalScrollView shortcutBar;
    private LinearLayout shortcutKeys;
    private TextView controlModifier;
    private TextView shiftModifier;
    private boolean controlModifierActive;
    private boolean shiftModifierActive;
    private int lastShortcutLayoutWidth = -1;

    TouchShortcutBarController(TE4Activity activity, TouchControls controls,
            Runnable openPhoneKeyboard, Runnable openPcKeyboard) {
        this.activity = activity;
        this.controls = controls;
        this.openPhoneKeyboard = openPhoneKeyboard;
        this.openPcKeyboard = openPcKeyboard;
        this.shortcutActionLookup = new ShortcutActionLookup(activity);
    }

    HorizontalScrollView create() {
        loadCustomShortcuts();

        int height = controls.dp(44);
        shortcutBar = new HorizontalScrollView(activity);
        shortcutBar.setHorizontalScrollBarEnabled(false);
        shortcutBar.setBackgroundColor(0x66202020);

        shortcutKeys = new LinearLayout(activity);
        shortcutKeys.setGravity(Gravity.CENTER_VERTICAL);
        shortcutKeys.setOrientation(LinearLayout.HORIZONTAL);
        shortcutBar.addView(shortcutKeys, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));

        render();

        FrameLayout.LayoutParams barLayout = new FrameLayout.LayoutParams(
                getShortcutBarWidth(), height, Gravity.BOTTOM | Gravity.END);
        barLayout.leftMargin = controls.dp(146);
        barLayout.rightMargin = controls.dp(4);
        barLayout.bottomMargin = controls.dp(5);
        activity.addContentView(shortcutBar, barLayout);
        controls.restoreOverlayWhenLaidOut(shortcutBar, "shortcut_bar", false);
        controls.attachDragHandle(shortcutBar, shortcutBar, "shortcut_bar", false, true);
        shortcutBar.setContentDescription(
                "Shortcut bar; swipe horizontally to scroll; hold a built-in key to move the bar");
        final View contentRoot = activity.findViewById(android.R.id.content);
        contentRoot.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if (right - left != lastShortcutLayoutWidth) {
                    lastShortcutLayoutWidth = right - left;
                    render();
                }
                bringShortcutBarToFront();
            }
        });
        return shortcutBar;
    }

    void bringShortcutBarToFront() {
        if (shortcutBar == null) return;
        ViewGroup contentRoot = activity.findViewById(android.R.id.content);
        if (shortcutBar.getParent() == null && contentRoot != null) {
            ViewGroup.LayoutParams params = shortcutBar.getLayoutParams();
            if (params != null) contentRoot.addView(shortcutBar, params);
        }
        if (shortcutBar.getParent() == contentRoot) shortcutBar.bringToFront();
    }

    void clearTouchModifiers() {
        if (!controlModifierActive && !shiftModifierActive) return;
        controlModifierActive = false;
        shiftModifierActive = false;
        updateModifierControl(controlModifier, false, "CTRL");
        updateModifierControl(shiftModifier, false, "SHIFT");
        activity.setTouchModifiers(false, false);
    }

    private void addControl(LinearLayout row, String label, final int keycode, boolean keyboard) {
        TextView control = controls.makeControl(label);
        if (keyboard) {
            control.setTextSize(20);
            control.setContentDescription(
                    "Open saved keyboard; hold to choose phone or PC keyboard");
        }
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), controls.dp(38));
        params.setMargins(controls.dp(2), 0, controls.dp(2), 0);
        row.addView(control, params);
        control.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (keyboard) {
                    openSelectedKeyboard();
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
        } else if (keyboard) {
            showAction = new Runnable() {
                @Override
                public void run() {
                    showKeyboardPicker();
                }
            };
        }
        controls.attachDragHandle(control, shortcutBar, "shortcut_bar",
                false, true, showAction);
    }

    private void addModifierControl(LinearLayout row, String label, final boolean isControl) {
        final TextView control = controls.makeControl(label);
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), controls.dp(38));
        params.setMargins(controls.dp(2), 0, controls.dp(2), 0);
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
        controls.attachDragHandle(control, shortcutBar, "shortcut_bar", false, true);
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

    private void render() {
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
            TextView control = controls.makeControl(shortcut.label);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(getShortcutButtonWidth(), controls.dp(38));
            params.setMargins(controls.dp(2), 0, controls.dp(2), 0);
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
        bringShortcutBarToFront();
    }

    private void openSelectedKeyboard() {
        String type = activity.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(KEYBOARD_TYPE_PREFERENCE, KEYBOARD_TYPE_PC);
        if (KEYBOARD_TYPE_PHONE.equals(type)) openPhoneKeyboard.run();
        else openPcKeyboard.run();
    }

    private void showKeyboardPicker() {
        final SharedPreferences preferences =
                activity.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        final String currentType = preferences.getString(
                KEYBOARD_TYPE_PREFERENCE, KEYBOARD_TYPE_PC);
        final int selected = KEYBOARD_TYPE_PHONE.equals(currentType) ? 0 : 1;
        new AlertDialog.Builder(activity)
                .setTitle("Choose keyboard")
                .setSingleChoiceItems(
                        new String[] { "Phone keyboard", "PC keyboard" }, selected,
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                String type = which == 0
                                        ? KEYBOARD_TYPE_PHONE : KEYBOARD_TYPE_PC;
                                if (!preferences.edit()
                                        .putString(KEYBOARD_TYPE_PREFERENCE, type).commit()) {
                                    Log.e("TE4", "Could not save keyboard choice");
                                    Toast.makeText(activity, "Could not save keyboard choice",
                                            Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void addAddShortcutControl() {
        TextView add = controls.makeControl("+");
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(getShortcutButtonWidth(), controls.dp(38));
        params.setMargins(controls.dp(2), 0, controls.dp(2), 0);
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
        return Math.max(controls.dp(120), screenWidth - controls.dp(150));
    }

    private int getShortcutButtonWidth() {
        int totalControls = SHORTCUT_UTILITY_COUNT + MAX_VISIBLE_SHORTCUT_KEYS;
        int totalMargins = controls.dp(totalControls * 4);
        int width = (getAvailableShortcutBarWidth() - totalMargins) / totalControls;
        return Math.min(controls.dp(46), Math.max(controls.dp(32), width));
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
                                render();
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
            action = shortcutActionLookup.findActions(shortcut.keycode);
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
        render();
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
}
