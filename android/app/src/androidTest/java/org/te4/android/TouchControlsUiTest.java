package org.te4.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.libsdl.app.SDLActivity;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class TouchControlsUiTest {
    @Test
    public void shortcutKeysAndCollapsibleControlToolbarWork() throws Exception {
        final android.app.Instrumentation instrumentation =
                InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        assertTrue(context.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putBoolean("control_toolbar_expanded", false)
                .putBoolean("mouse_buttons_visible", true)
                .putBoolean("initial_storage_picker_skipped", true)
                .commit());

        Intent intent = new Intent(context, TE4Activity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        final Activity activity = instrumentation.startActivitySync(intent);
        try {
            Field gameDataReadyField = TE4Activity.class.getDeclaredField("gameDataReady");
            gameDataReadyField.setAccessible(true);
            Field nativeThreadField = SDLActivity.class.getDeclaredField("mSDLThread");
            nativeThreadField.setAccessible(true);
            long startupDeadline = SystemClock.uptimeMillis() + 120_000;
            while (SystemClock.uptimeMillis() < startupDeadline
                    && (!gameDataReadyField.getBoolean(activity)
                    || nativeThreadField.get(null) == null)) {
                SystemClock.sleep(250);
            }
            assertTrue("Game data did not finish installing",
                    gameDataReadyField.getBoolean(activity));
            assertNotNull("SDL did not start", nativeThreadField.get(null));
            instrumentation.waitForIdleSync();
            FrameLayout root = activity.findViewById(android.R.id.content);
            HorizontalScrollView shortcutBar = (HorizontalScrollView) findByDescription(root,
                    "Shortcut bar; swipe horizontally to scroll; hold a built-in key to move the bar");
            assertNotNull(shortcutBar);
            LinearLayout keys = (LinearLayout) shortcutBar.getChildAt(0);
            String[] expectedLabels = {
                "⌨", "+", "ESC", "TAB", "g", "i", "p", "r",
                "PGUP", "PGDN", "CTRL", "SHIFT"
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
                instrumentation.waitForIdleSync();
                SystemClock.sleep(100);
            }
            assertTrue(shortcutBar.getWidth() > 0);
            assertTrue(keys.getChildAt(expectedLabels.length - 1).getRight()
                    <= shortcutBar.getWidth() + shortcutBar.getScrollX());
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
                }
            });
            assertFalse(controlModifier.isActivated());
            assertFalse(shiftModifier.isActivated());
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    toolbarToggle.performClick();
                }
            });
            assertEquals(View.GONE, toolbarButtons.getVisibility());
        } finally {
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.finish();
                }
            });
        }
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
}
