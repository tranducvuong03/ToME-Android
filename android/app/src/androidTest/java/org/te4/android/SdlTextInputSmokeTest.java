package org.te4.android;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.InputDevice;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.libsdl.app.SDLActivity;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class SdlTextInputSmokeTest {
    private static final int SDLK_DOWN = 1073741905;
    private static final int SDLK_HOME = 1073741898;
    private static final int SDLK_RIGHT = 1073741903;
    private static final int SDLK_RETURN = 13;
    private static final int SDLK_X = 120;

    @Test
    public void virtualKeyboardTypesInUsernameField() throws Exception {
        android.app.Instrumentation instrumentation =
                InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        assertTrue(context.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putBoolean("initial_storage_picker_skipped", true)
                .putBoolean("control_toolbar_expanded", false)
                .putBoolean("mouse_buttons_visible", true)
                .commit());

        Intent intent = new Intent(context, TE4Activity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final TE4Activity activity = (TE4Activity) instrumentation.startActivitySync(intent);
        try {
            Field gameDataReadyField = TE4Activity.class.getDeclaredField("gameDataReady");
            gameDataReadyField.setAccessible(true);
            Field nativeThreadField = SDLActivity.class.getDeclaredField("mSDLThread");
            nativeThreadField.setAccessible(true);
            long gameReadyDeadline = SystemClock.uptimeMillis() + 120_000;
            while (SystemClock.uptimeMillis() < gameReadyDeadline
                    && (!gameDataReadyField.getBoolean(activity)
                    || nativeThreadField.get(null) == null)) {
                SystemClock.sleep(250);
            }
            assertTrue("Game data did not finish loading", gameDataReadyField.getBoolean(activity));
            assertNotNull("SDL game thread did not start", nativeThreadField.get(null));

            Bitmap startup = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(startup);
            int screenWidth = startup.getWidth();
            int screenHeight = startup.getHeight();
            startup.recycle();
            tapScreen(instrumentation, screenWidth, screenHeight, 0.414f, 0.674f);
            assertTrue("The main menu did not finish loading",
                    waitForPublicLog(context,
                            "done loading module\tTales of Maj'Eyal Main Menu", 120_000));

            Field textEditField = SDLActivity.class.getDeclaredField("mTextEdit");
            textEditField.setAccessible(true);
            View textEdit = tapUsernameField(
                    instrumentation, activity, screenWidth, screenHeight, textEditField);
            assertNotNull("Could not focus the main-menu Username field", textEdit);
            hideImeOnly(instrumentation, activity, textEdit);

            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(750);
            Bitmap emptyUsernameValidation =
                    instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(emptyUsernameValidation);
            saveScreenshot(context, emptyUsernameValidation,
                    "te4-username-validation-empty.png");
            sendTouchKey(activity, 27);
            SystemClock.sleep(500);

            textEdit = tapUsernameField(
                    instrumentation, activity, screenWidth, screenHeight, textEditField);
            assertNotNull("Could not refocus the Username field", textEdit);
            hideImeOnly(instrumentation, activity, textEdit);

            final View toolbarToggle = findByDescription(
                    activity.findViewById(android.R.id.content),
                    "Expand or collapse the touch-control toolbar");
            assertNotNull("Touch-control toolbar toggle is missing", toolbarToggle);
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    toolbarToggle.performClick();
                }
            });
            final View keyboardToggle = findByDescription(
                    activity.findViewById(android.R.id.content),
                    "Open saved keyboard; hold to choose phone or PC keyboard");
            assertNotNull("Built-in keyboard shortcut is missing", keyboardToggle);
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    keyboardToggle.performClick();
                }
            });
            final View keyboard = findByDescription(
                    activity.findViewById(android.R.id.content), "Built-in PC keyboard");
            assertNotNull("Built-in PC keyboard did not open", keyboard);
            assertEquals(View.VISIBLE, keyboard.getVisibility());

            for (String letter : new String[] { "T", "E", "S", "T", "U", "S", "E", "R" }) {
                final View key = findClickableText(keyboard, letter);
                assertNotNull("PC keyboard key is missing: " + letter, key);
                instrumentation.runOnMainSync(new Runnable() {
                    @Override
                    public void run() {
                        key.performClick();
                    }
                });
            }

            final View closeKeyboard = findByDescription(keyboard, "Close PC keyboard");
            assertNotNull(closeKeyboard);
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    closeKeyboard.performClick();
                }
            });
            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(750);
            Bitmap typedUsernameValidation =
                    instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(typedUsernameValidation);
            saveScreenshot(context, typedUsernameValidation,
                    "te4-username-validation-typed.png");
            assertTrue("PC keyboard input did not reach the Username field",
                    countChangedPixels(emptyUsernameValidation, typedUsernameValidation) > 100);
            emptyUsernameValidation.recycle();
            typedUsernameValidation.recycle();
        } finally {
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.finish();
                }
            });
        }
    }

    @Test
    public void imeShiftedPunctuationReachesSdlWithShiftModifier() throws Exception {
        android.app.Instrumentation instrumentation =
                InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        assertTrue(context.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putBoolean("initial_storage_picker_skipped", true)
                .putBoolean("control_toolbar_expanded", false)
                .putBoolean("mouse_buttons_visible", true)
                .commit());

        Intent intent = new Intent(context, TE4Activity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final TE4Activity activity = (TE4Activity) instrumentation.startActivitySync(intent);
        try {
            Field gameDataReadyField = TE4Activity.class.getDeclaredField("gameDataReady");
            gameDataReadyField.setAccessible(true);
            Field nativeThreadField = SDLActivity.class.getDeclaredField("mSDLThread");
            nativeThreadField.setAccessible(true);

            long deadline = SystemClock.uptimeMillis() + 120_000;
            while (SystemClock.uptimeMillis() < deadline
                    && (!gameDataReadyField.getBoolean(activity)
                    || nativeThreadField.get(null) == null)) {
                SystemClock.sleep(250);
            }
            assertTrue(gameDataReadyField.getBoolean(activity));
            assertNotNull(nativeThreadField.get(null));

            Bitmap startup = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(startup);
            int screenWidth = startup.getWidth();
            int screenHeight = startup.getHeight();
            saveScreenshot(context, startup, "te4-startup-before-key-nav.png");
            startup.recycle();
            tapScreen(instrumentation, screenWidth, screenHeight, 0.414f, 0.674f);
            SystemClock.sleep(1000);
            saveUiScreenshot(context, instrumentation, "te4-startup-after-welcome.png");
            verifyTouchControls(instrumentation, activity);

            assertTrue("The game main menu did not finish loading",
                    waitForPublicLog(context,
                            "done loading module\tTales of Maj'Eyal Main Menu", 120_000));
            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(1500);

            Field textEditField = SDLActivity.class.getDeclaredField("mTextEdit");
            textEditField.setAccessible(true);
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.setTouchTextInput(true);
                    SDLActivity.showTextInput(0, 0, 1, 1);
                }
            });
            long textInputDeadline = SystemClock.uptimeMillis() + 10_000;
            View loadedTextEdit = (View) textEditField.get(null);
            while (loadedTextEdit == null && SystemClock.uptimeMillis() < textInputDeadline) {
                SystemClock.sleep(250);
                loadedTextEdit = (View) textEditField.get(null);
            }
            assertNotNull("New Game did not open SDL's character-name input", loadedTextEdit);
            final View textEdit = loadedTextEdit;
            restoreShortcutBarAfterNewGame(instrumentation, activity);
            saveUiScreenshot(context, instrumentation, "te4-new-game-name.png");

            final InputConnection[] connection = new InputConnection[1];
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    connection[0] = textEdit.onCreateInputConnection(new EditorInfo());
                }
            });
            assertNotNull("SDL's text input view has no InputConnection", connection[0]);

            final String offlineText = "AndroidSmoke";
            final boolean[] committed = new boolean[1];
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    committed[0] = connection[0].commitText(offlineText, 1);
                }
            });
            assertTrue("SDL rejected the character name from the IME", committed[0]);
            assertEquals(offlineText, connection[0]
                    .getTextBeforeCursor(offlineText.length(), 0).toString());
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.setTouchTextInput(false);
                    InputMethodManager inputMethodManager =
                            (InputMethodManager) activity.getSystemService(
                                    Context.INPUT_METHOD_SERVICE);
                    assertNotNull(inputMethodManager);
                    inputMethodManager.hideSoftInputFromWindow(textEdit.getWindowToken(), 0);
                }
            });
            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(1500);
            saveUiScreenshot(context, instrumentation, "te4-character-creation.png");
            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(1000);
            saveUiScreenshot(context, instrumentation, "te4-tutorial-selection.png");
            sendTouchKey(activity, SDLK_RETURN);
            SystemClock.sleep(20_000);
            saveUiScreenshot(context, instrumentation, "te4-tutorial-game.png");

            verifyKeyBindingsCaptureLess(instrumentation, activity, context);
        } finally {
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.finish();
                }
            });
        }
    }

    private static void verifyKeyBindingsCaptureLess(
            final android.app.Instrumentation instrumentation,
            final TE4Activity activity, Context context) throws Exception {
        SystemClock.sleep(3000);
        Field textEditField = SDLActivity.class.getDeclaredField("mTextEdit");
        textEditField.setAccessible(true);
        final View textEdit = (View) textEditField.get(null);
        assertNotNull("SDL did not create its text input view", textEdit);
        hideSoftKeyboard(instrumentation, activity, textEdit);

        String logBefore = readPublicLog(context);
        sendTouchKey(activity, 27);
        SystemClock.sleep(1000);
        sendTouchKey(activity, 27);
        SystemClock.sleep(1000);
        saveUiScreenshot(context, instrumentation, "te4-game-menu.png");
        for (int i = 0; i < 7; i++) sendTouchKey(activity, SDLK_DOWN);
        sendTouchKey(activity, SDLK_RETURN);
        SystemClock.sleep(1500);

        Bitmap keyBindingsTable = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(keyBindingsTable);
        saveScreenshot(context, keyBindingsTable, "te4-keybindings-table.png");
        keyBindingsTable.recycle();

        sendTouchKey(activity, SDLK_HOME);
        sendTouchKey(activity, SDLK_DOWN);
        sendTouchKey(activity, SDLK_RIGHT);
        sendTouchKey(activity, SDLK_RETURN);
        SystemClock.sleep(1500);
        Bitmap keyBindingCaptureDialog = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(keyBindingCaptureDialog);
        saveScreenshot(context, keyBindingCaptureDialog, "te4-keybindings-capture-dialog.png");
        keyBindingCaptureDialog.recycle();

        sendTouchKey(activity, SDLK_X);
        SystemClock.sleep(500);
        String logAfterProbe = readPublicLog(context);
        String probeLog = logAfterProbe.substring(Math.min(logBefore.length(),
                logAfterProbe.length()));
        assertTrue("Key Bindings did not capture a physical key",
                probeLog.contains("Binding") && probeLog.contains("to sym:"));
        sendTouchKey(activity, SDLK_RETURN);

        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                activity.setTouchTextInput(true);
                SDLActivity.showTextInput(0, 0, 1, 1);
            }
        });
        final InputConnection[] connection = new InputConnection[1];
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                connection[0] = textEdit.onCreateInputConnection(new EditorInfo());
            }
        });
        assertNotNull("SDL's text input view has no InputConnection", connection[0]);
        final boolean[] committed = new boolean[1];
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                committed[0] = connection[0].commitText("<", 1);
            }
        });
        assertTrue("SDL rejected the < key from the IME", committed[0]);
        SystemClock.sleep(1000);
        assertTrue("SDL processed < without the Shift modifier",
                waitForShiftedCommaEvent(context));
        hideSoftKeyboard(instrumentation, activity, textEdit);

        String logAfterBinding = waitForKeyBindingLog(context, logBefore);
        String newLog = logAfterBinding.substring(Math.min(logBefore.length(),
                logAfterBinding.length()));
        assertTrue("The IME event did not include Shift+Comma",
                newLog.contains("Android key snapshot scancode=54 shift=1"));
        assertTrue("Key Bindings did not save the entered character as uni:<",
                newLog.contains("to uni:<"));

        Bitmap keyBindingsScreen = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(keyBindingsScreen);
        saveScreenshot(context, keyBindingsScreen, "te4-keybindings-after-less.png");
        keyBindingsScreen.recycle();

        sendTouchKey(activity, 27);
        sendTouchKey(activity, 27);
        SystemClock.sleep(500);
        File remapFile = new File(context.getFilesDir(),
                ".t-engine/4.0/tome/keybinds2.cfg");
        assertTrue("Key Bindings did not save the new binding", remapFile.isFile());
        assertTrue("Saved binding does not preserve <", readUtf8(remapFile).contains("uni:<"));
    }

    private static void hideSoftKeyboard(
            final android.app.Instrumentation instrumentation,
            final TE4Activity activity, final View textEdit) {
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                activity.setTouchTextInput(false);
                InputMethodManager inputMethodManager =
                        (InputMethodManager) activity.getSystemService(
                                Context.INPUT_METHOD_SERVICE);
                assertNotNull(inputMethodManager);
                inputMethodManager.hideSoftInputFromWindow(textEdit.getWindowToken(), 0);
            }
        });

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            SystemClock.sleep(750);
            return;
        }

        long deadline = SystemClock.uptimeMillis() + 5000;
        final boolean[] imeVisible = new boolean[1];
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    WindowInsets insets = activity.getWindow().getDecorView()
                            .getRootWindowInsets();
                    imeVisible[0] = insets != null && insets.isVisible(WindowInsets.Type.ime());
                }
            });
            if (!imeVisible[0]) return;
            SystemClock.sleep(100);
        }
        assertFalse("Android soft keyboard did not close", imeVisible[0]);
    }

    private static void verifyTouchControls(
            final android.app.Instrumentation instrumentation, final Activity activity) {
        FrameLayout root = activity.findViewById(android.R.id.content);
        HorizontalScrollView shortcutBar = null;
        long controlsDeadline = SystemClock.uptimeMillis() + 10_000;
        while (shortcutBar == null && SystemClock.uptimeMillis() < controlsDeadline) {
            shortcutBar = (HorizontalScrollView) findByDescription(root,
                    "Shortcut bar; swipe horizontally to scroll; hold a built-in key to move the bar");
            if (shortcutBar == null) SystemClock.sleep(100);
        }
        assertNotNull(shortcutBar);
        LinearLayout keys = (LinearLayout) shortcutBar.getChildAt(0);
        String[] expectedLabels = {
            "+", "ESC", "TAB", "g", "i", "p", "r", "PGUP", "PGDN"
        };
        assertTrue(keys.getChildCount() >= expectedLabels.length);
        for (int i = 0; i < expectedLabels.length; i++) {
            assertEquals(expectedLabels[i], ((TextView) keys.getChildAt(i)).getText().toString());
        }
        long layoutDeadline = SystemClock.uptimeMillis() + 10_000;
        while (SystemClock.uptimeMillis() < layoutDeadline
                && (shortcutBar.getWidth() == 0
                || keys.getChildAt(expectedLabels.length - 1).getRight()
                        > shortcutBar.getWidth() + shortcutBar.getScrollX())) {
            SystemClock.sleep(100);
        }
        assertTrue(shortcutBar.getWidth() > 0);
        assertTrue(keys.getChildAt(expectedLabels.length - 1).getRight()
                <= shortcutBar.getWidth() + shortcutBar.getScrollX());
        assertTrue(keys.getChildAt(expectedLabels.length).getLeft()
                >= shortcutBar.getWidth() + shortcutBar.getScrollX());
        for (int i = 2; i < expectedLabels.length; i++) {
            String label = ((TextView) keys.getChildAt(i)).getText().toString();
            assertFalse("<".equals(label) || ">".equals(label)
                    || "LEFT".equals(label) || "RIGHT".equals(label));
        }

        final View toolbarToggle = findByDescription(root,
                "Expand or collapse the touch-control toolbar");
        final LinearLayout toolbarButtons = (LinearLayout) findByDescription(root,
                "Touch-control toolbar buttons");
        assertNotNull(toolbarToggle);
        assertNotNull(toolbarButtons);
        assertEquals(View.GONE, toolbarButtons.getVisibility());
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                toolbarToggle.performClick();
            }
        });
        assertEquals(View.VISIBLE, toolbarButtons.getVisibility());
        assertEquals("BAR", ((TextView) toolbarButtons.getChildAt(0)).getText().toString());
        assertEquals("PAD", ((TextView) toolbarButtons.getChildAt(1)).getText().toString());
        assertEquals("MOUSE", ((TextView) toolbarButtons.getChildAt(2)).getText().toString());
        assertEquals("⌨", ((TextView) toolbarButtons.getChildAt(3)).getText().toString());
        assertNotNull(findByDescription(toolbarButtons,
                "Open saved keyboard; hold to choose phone or PC keyboard"));
        assertTrue(findByDescription(shortcutBar,
                "Open saved keyboard; hold to choose phone or PC keyboard") == null);

        final LinearLayout mouseButtons = (LinearLayout) findByDescription(root,
                "Separate left and right mouse buttons");
        final View mouseToggle = toolbarButtons.getChildAt(2);
        assertNotNull(mouseButtons);
        assertEquals(View.VISIBLE, mouseButtons.getVisibility());
        assertEquals("LEFT", ((TextView) mouseButtons.getChildAt(0)).getText().toString());
        assertEquals("RIGHT", ((TextView) mouseButtons.getChildAt(1)).getText().toString());
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                mouseToggle.performClick();
            }
        });
        assertEquals(View.GONE, mouseButtons.getVisibility());
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                mouseToggle.performClick();
            }
        });
        assertEquals(View.VISIBLE, mouseButtons.getVisibility());

        final TextView controlModifier = findShortcut(keys, "CTRL");
        final TextView shiftModifier = findShortcut(keys, "SHIFT");
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                controlModifier.performClick();
                shiftModifier.performClick();
            }
        });
        assertTrue(controlModifier.isActivated());
        assertTrue(shiftModifier.isActivated());
        assertTrue(controlModifier.getContentDescription().toString().contains("active"));
        assertTrue(shiftModifier.getContentDescription().toString().contains("active"));
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                controlModifier.performClick();
                shiftModifier.performClick();
                toolbarButtons.getChildAt(0).performClick();
            }
        });
        assertEquals(View.GONE, shortcutBar.getVisibility());
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                toolbarToggle.performClick();
            }
        });
        assertFalse(controlModifier.isActivated());
        assertFalse(shiftModifier.isActivated());
        assertEquals(View.GONE, toolbarButtons.getVisibility());
    }

    private static void restoreShortcutBarAfterNewGame(
            final android.app.Instrumentation instrumentation, final Activity activity) {
        final View toolbarToggle = findByDescription(activity.findViewById(android.R.id.content),
                "Expand or collapse the touch-control toolbar");
        final LinearLayout toolbarButtons = (LinearLayout) findByDescription(
                activity.findViewById(android.R.id.content), "Touch-control toolbar buttons");
        final HorizontalScrollView shortcutBar = (HorizontalScrollView) findByDescription(
                activity.findViewById(android.R.id.content),
                "Shortcut bar; swipe horizontally to scroll; hold a built-in key to move the bar");
        assertNotNull(toolbarToggle);
        assertNotNull(toolbarButtons);
        assertNotNull(shortcutBar);
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                toolbarToggle.performClick();
                toolbarButtons.getChildAt(0).performClick();
            }
        });
        assertEquals(View.VISIBLE, shortcutBar.getVisibility());
        LinearLayout keys = (LinearLayout) shortcutBar.getChildAt(0);
        assertTrue(keys.getChildCount() >= 9);
        assertEquals("+", ((TextView) keys.getChildAt(0)).getText().toString());
        assertEquals("ESC", ((TextView) keys.getChildAt(1)).getText().toString());
        assertEquals("PGDN", ((TextView) keys.getChildAt(8)).getText().toString());
    }

    private static View findByDescription(View view, String description) {
        if (description.equals(view.getContentDescription())) return view;
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View match = findByDescription(group.getChildAt(i), description);
            if (match != null) return match;
        }
        return null;
    }

    private static TextView findShortcut(LinearLayout keys, String label) {
        for (int i = 0; i < keys.getChildCount(); i++) {
            TextView control = (TextView) keys.getChildAt(i);
            if (label.contentEquals(control.getText())) return control;
        }
        throw new AssertionError("Shortcut not found: " + label);
    }

    private static View findClickableText(View view, String text) {
        if (view instanceof TextView && view.isClickable()
                && text.contentEquals(((TextView) view).getText())) {
            return view;
        }
        if (!(view instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View match = findClickableText(group.getChildAt(i), text);
            if (match != null) return match;
        }
        return null;
    }

    private static View tapUsernameField(android.app.Instrumentation instrumentation,
            TE4Activity activity, int screenWidth, int screenHeight, Field textEditField)
            throws Exception {
        float[][] positions = {
            { 0.27f, 0.35f },
            { 0.43f, 0.52f },
            { 0.27f, 0.52f },
            { 0.43f, 0.35f },
        };
        for (float[] position : positions) {
            tapScreen(instrumentation, screenWidth, screenHeight, position[0], position[1]);
            long deadline = SystemClock.uptimeMillis() + 1500;
            while (SystemClock.uptimeMillis() < deadline && textEditField.get(null) == null) {
                SystemClock.sleep(100);
            }
            View textEdit = (View) textEditField.get(null);
            if (textEdit != null) return textEdit;
        }
        return null;
    }

    private static void hideImeOnly(final android.app.Instrumentation instrumentation,
            final TE4Activity activity, final View textEdit) {
        instrumentation.runOnMainSync(new Runnable() {
            @Override
            public void run() {
                InputMethodManager inputMethodManager =
                        (InputMethodManager) activity.getSystemService(
                                Context.INPUT_METHOD_SERVICE);
                assertNotNull(inputMethodManager);
                inputMethodManager.hideSoftInputFromWindow(textEdit.getWindowToken(), 0);
            }
        });
        SystemClock.sleep(750);
    }

    private static int countChangedPixels(Bitmap first, Bitmap second) {
        assertEquals(first.getWidth(), second.getWidth());
        assertEquals(first.getHeight(), second.getHeight());
        int left = first.getWidth() * 35 / 100;
        int right = first.getWidth() * 65 / 100;
        int top = first.getHeight() * 40 / 100;
        int bottom = first.getHeight() * 60 / 100;
        int changed = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if (first.getPixel(x, y) != second.getPixel(x, y)) changed++;
            }
        }
        return changed;
    }

    private static void sendTouchKey(TE4Activity activity, int keycode) {
        activity.sendTouchKey(keycode);
        SystemClock.sleep(250);
    }

    private static String waitForKeyBindingLog(Context context, String initialLog)
            throws Exception {
        long deadline = SystemClock.uptimeMillis() + 10_000;
        while (SystemClock.uptimeMillis() < deadline) {
            String log = readPublicLog(context);
            String addedLog = log.substring(Math.min(initialLog.length(), log.length()));
            if (addedLog.contains("to uni:<")) return log;
            SystemClock.sleep(250);
        }
        return readPublicLog(context);
    }

    private static boolean waitForPublicLog(Context context, String text, long timeoutMs)
            throws Exception {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        while (SystemClock.uptimeMillis() < deadline) {
            if (readPublicLog(context).contains(text)) return true;
            SystemClock.sleep(250);
        }
        return false;
    }

    private static String readUtf8(File file) throws Exception {
        try (InputStream input = new FileInputStream(file);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void saveScreenshot(Context context, Bitmap screenshot, String fileName)
            throws Exception {
        ContentValues screenshotValues = new ContentValues();
        screenshotValues.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
        screenshotValues.put(MediaStore.Downloads.MIME_TYPE, "image/png");
        screenshotValues.put(MediaStore.Downloads.RELATIVE_PATH,
                Environment.DIRECTORY_DOWNLOADS);
        Uri screenshotUri = context.getContentResolver().insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, screenshotValues);
        assertNotNull(screenshotUri);
        try (OutputStream stream = context.getContentResolver().openOutputStream(screenshotUri)) {
            assertNotNull(stream);
            assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream));
        }
    }

    private static void saveUiScreenshot(Context context,
            android.app.Instrumentation instrumentation, String fileName) throws Exception {
        Bitmap screenshot = instrumentation.getUiAutomation().takeScreenshot();
        assertNotNull(screenshot);
        saveScreenshot(context, screenshot, fileName);
        screenshot.recycle();
    }

    private static boolean waitForShiftedCommaEvent(Context context) throws Exception {
        long deadline = SystemClock.uptimeMillis() + 10_000;
        while (SystemClock.uptimeMillis() < deadline) {
            String log = readPublicLog(context);
            if (log.contains("Android key snapshot scancode=54 shift=1")) return true;
            SystemClock.sleep(250);
        }
        return false;
    }

    private static String readPublicLog(Context context) throws Exception {
        String[] columns = { MediaStore.MediaColumns._ID };
        try (Cursor cursor = context.getContentResolver().query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                        + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                new String[] { "te4_log.txt",
                        Environment.DIRECTORY_DOWNLOADS + "/Tales of Maj'Eyal/" }, null)) {
            if (cursor == null || !cursor.moveToFirst()) return "";
            Uri logUri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    Long.toString(cursor.getLong(0)));
            try (InputStream input = context.getContentResolver().openInputStream(logUri);
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                if (input == null) return "";
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                return output.toString(StandardCharsets.UTF_8.name());
            }
        }
    }

    private static void tapScreen(android.app.Instrumentation instrumentation,
            int width, int height, float xFraction, float yFraction) {
        float x = width * xFraction;
        float y = height * yFraction;
        long downTime = SystemClock.uptimeMillis();
        android.app.UiAutomation automation = instrumentation.getUiAutomation();

        android.view.MotionEvent down = android.view.MotionEvent.obtain(
                downTime, downTime, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(automation.injectInputEvent(down, true));
        } finally {
            down.recycle();
        }

        long upTime = SystemClock.uptimeMillis();
        android.view.MotionEvent up = android.view.MotionEvent.obtain(
                downTime, upTime, android.view.MotionEvent.ACTION_UP, x, y, 0);
        up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try {
            assertTrue(automation.injectInputEvent(up, true));
        } finally {
            up.recycle();
        }
    }
}
