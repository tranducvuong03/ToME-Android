package org.te4.android;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.libsdl.app.SDLActivity;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class LoginScreenCaptureSmokeTest {
    @Test
    public void capturesOfflineGameLoginScreen() throws Exception {
        Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        Context targetContext = instrumentation.getTargetContext();
        assertTrue(targetContext.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
                .putBoolean("initial_storage_picker_skipped", true)
                .commit());

        Intent intent = new Intent(targetContext, TE4Activity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Activity activity = instrumentation.startActivitySync(intent);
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

            SystemClock.sleep(5000);
            Bitmap screenshot = instrumentation.getUiAutomation().takeScreenshot();
            assertNotNull(screenshot);

            File output = new File(InstrumentationRegistry.getInstrumentation().getContext()
                    .getFilesDir(), "te4-login-screen.png");
            try (FileOutputStream stream = new FileOutputStream(output)) {
                assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream));
            }
            assertTrue(output.isFile());
            assertTrue(output.length() > 0);
        } finally {
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    activity.finish();
                }
            });
        }
    }
}
