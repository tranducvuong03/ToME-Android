package org.te4.android;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class VirtualKeyboardView extends LinearLayout {
    private static final int SDL_SCANCODE_MASK = 1 << 30;
    private static final int SDLK_BACKSPACE = 8;
    private static final int SDLK_TAB = 9;
    private static final int SDLK_RETURN = 13;
    private static final int SDLK_SPACE = 32;
    private static final int SDLK_INSERT = SDL_SCANCODE_MASK | 73;
    private static final int SDLK_HOME = SDL_SCANCODE_MASK | 74;
    private static final int SDLK_PAGEUP = SDL_SCANCODE_MASK | 75;
    private static final int SDLK_DELETE = SDL_SCANCODE_MASK | 76;
    private static final int SDLK_END = SDL_SCANCODE_MASK | 77;
    private static final int SDLK_PAGEDOWN = SDL_SCANCODE_MASK | 78;
    private static final int SDLK_RIGHT = SDL_SCANCODE_MASK | 79;
    private static final int SDLK_LEFT = SDL_SCANCODE_MASK | 80;
    private static final int SDLK_DOWN = SDL_SCANCODE_MASK | 81;
    private static final int SDLK_UP = SDL_SCANCODE_MASK | 82;

    private final TE4Activity activity;
    private final List<TextView> modifierButtons = new ArrayList<>();
    private boolean controlActive;
    private boolean shiftActive;
    private boolean altActive;
    private boolean metaActive;

    VirtualKeyboardView(TE4Activity activity, final Runnable onDismiss) {
        super(activity);
        this.activity = activity;
        setOrientation(VERTICAL);
        setPadding(dp(4), dp(3), dp(4), dp(3));
        setBackgroundColor(0xEE202020);
        setElevation(dp(8));
        setContentDescription("Built-in PC keyboard");

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("PC KEYBOARD");
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(12);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(28), 1f));

        TextView close = new TextView(activity);
        close.setText("×");
        close.setTextColor(Color.WHITE);
        close.setTextSize(22);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("Close PC keyboard");
        close.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                clearModifiers();
                onDismiss.run();
            }
        });
        header.addView(close, new LinearLayout.LayoutParams(dp(42), dp(28)));
        addView(header);

        addKeyRow(key("ESC", 27), key("F1", functionKey(58)), key("F2", functionKey(59)),
                key("F3", functionKey(60)), key("F4", functionKey(61)),
                key("F5", functionKey(62)), key("F6", functionKey(63)),
                key("F7", functionKey(64)), key("F8", functionKey(65)),
                key("F9", functionKey(66)), key("F10", functionKey(67)),
                key("F11", functionKey(68)), key("F12", functionKey(69)));
        addKeyRow(key("`/~", '`'), key("1/!", '1'), key("2/@", '2'), key("3/#", '3'),
                key("4/$", '4'), key("5/%", '5'), key("6/^", '6'), key("7/&", '7'),
                key("8/*", '8'), key("9/(", '9'), key("0/)", '0'), key("-/_", '-'),
                key("=/+", '='), key("BACK", SDLK_BACKSPACE, 1.7f));
        addKeyRow(key("TAB", SDLK_TAB, 1.5f), key("Q", 'q'), key("W", 'w'), key("E", 'e'),
                key("R", 'r'), key("T", 't'), key("Y", 'y'), key("U", 'u'), key("I", 'i'),
                key("O", 'o'), key("P", 'p'), key("[/{", '['), key("]/}", ']'),
                key("\\/|", '\\'));
        addKeyRow(key("CAPS", SDL_SCANCODE_MASK | 57, 1.8f), key("A", 'a'), key("S", 's'),
                key("D", 'd'), key("F", 'f'), key("G", 'g'), key("H", 'h'), key("J", 'j'),
                key("K", 'k'), key("L", 'l'), key(";/:", ';'), key("'/\"", '\''),
                key("ENTER", SDLK_RETURN, 2.0f));
        addKeyRow(modifier("SHIFT", Modifier.SHIFT, 2.1f), key("Z", 'z'), key("X", 'x'),
                key("C", 'c'), key("V", 'v'), key("B", 'b'), key("N", 'n'), key("M", 'm'),
                key(",/<", ','), key("./>", '.'), key("/?", '/'),
                modifier("SHIFT", Modifier.SHIFT, 2.1f));
        addKeyRow(modifier("CTRL", Modifier.CONTROL, 1.5f),
                modifier("ALT", Modifier.ALT, 1.3f),
                modifier("META", Modifier.META, 1.5f), key("SPACE", SDLK_SPACE, 4.0f),
                modifier("ALT", Modifier.ALT, 1.3f),
                modifier("META", Modifier.META, 1.5f),
                modifier("CTRL", Modifier.CONTROL, 1.5f), key("INS", SDLK_INSERT),
                key("DEL", SDLK_DELETE), key("HOME", SDLK_HOME), key("END", SDLK_END),
                key("PGUP", SDLK_PAGEUP), key("PGDN", SDLK_PAGEDOWN),
                key("←", SDLK_LEFT), key("↑", SDLK_UP), key("↓", SDLK_DOWN),
                key("→", SDLK_RIGHT));
    }

    private void addKeyRow(Key... keys) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (final Key key : keys) {
            TextView button = new TextView(activity);
            button.setText(key.label);
            button.setTextColor(Color.WHITE);
            button.setTextSize(11);
            button.setGravity(Gravity.CENTER);
            button.setSingleLine(true);
            button.setBackgroundColor(0x99525252);
            button.setContentDescription(key.label);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    0, dp(34), key.weight);
            params.setMargins(dp(1), dp(1), dp(1), dp(1));
            row.addView(button, params);
            if (key.modifier == Modifier.NONE) {
                button.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        activity.sendTouchKeyWithModifiers(
                                key.keycode, controlActive, shiftActive, altActive, metaActive,
                                getTextCodePoint(key.keycode));
                        clearModifiers();
                    }
                });
            } else {
                modifierButtons.add(button);
                button.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View view) {
                        toggleModifier(key.modifier);
                    }
                });
            }
        }
        addView(row, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(36)));
    }

    private void toggleModifier(Modifier modifier) {
        switch (modifier) {
            case CONTROL:
                controlActive = !controlActive;
                break;
            case SHIFT:
                shiftActive = !shiftActive;
                break;
            case ALT:
                altActive = !altActive;
                break;
            case META:
                metaActive = !metaActive;
                break;
            default:
                return;
        }
        updateModifierButtons();
    }

    private void clearModifiers() {
        controlActive = false;
        shiftActive = false;
        altActive = false;
        metaActive = false;
        updateModifierButtons();
    }

    private void updateModifierButtons() {
        for (TextView button : modifierButtons) {
            String label = button.getText().toString();
            boolean active = ("CTRL".equals(label) && controlActive)
                    || ("SHIFT".equals(label) && shiftActive)
                    || ("ALT".equals(label) && altActive)
                    || ("META".equals(label) && metaActive);
            button.setActivated(active);
            button.setBackgroundColor(active ? 0xFF365C84 : 0x99525252);
        }
    }

    private Key key(String label, int keycode) {
        return key(label, keycode, 1f);
    }

    private Key key(String label, int keycode, float weight) {
        return new Key(label, keycode, weight, Modifier.NONE);
    }

    private Key modifier(String label, Modifier modifier, float weight) {
        return new Key(label, 0, weight, modifier);
    }

    private int functionKey(int scanCode) {
        return SDL_SCANCODE_MASK | scanCode;
    }

    private int getTextCodePoint(int keycode) {
        if (controlActive || altActive || metaActive || keycode < ' ' || keycode > '~') {
            return 0;
        }
        if (!shiftActive) return keycode;
        if (keycode >= 'a' && keycode <= 'z') return Character.toUpperCase(keycode);

        String unshifted = "`1234567890-=[]\\;',./";
        String shifted = "~!@#$%^&*()_+{}|:\"<>?";
        int index = unshifted.indexOf(keycode);
        return index < 0 ? keycode : shifted.charAt(index);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private enum Modifier {
        NONE, CONTROL, SHIFT, ALT, META
    }

    private static final class Key {
        final String label;
        final int keycode;
        final float weight;
        final Modifier modifier;

        Key(String label, int keycode, float weight, Modifier modifier) {
            this.label = label;
            this.keycode = keycode;
            this.weight = weight;
            this.modifier = modifier;
        }
    }
}
