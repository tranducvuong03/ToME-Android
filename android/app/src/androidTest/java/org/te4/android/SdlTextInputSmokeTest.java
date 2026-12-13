package org.te4.android;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.libsdl.app.SDLActivity;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.OutputStream;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class SdlTextInputSmokeTest {
    @Test
    public void committedImeTextReachesSdlInputConnection() throws Exception {
        android.app.Instrumentation instrumentation =
                InstrumentationRegistry.getInstrumentation();
        Context context = instrumentation.getTargetContext();
        assertTrue(context.getSharedPreferences("te4_controls", Context.MODE_PRIVATE).edit()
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
            ContentValues screenshotValues = new ContentValues();
            screenshotValues.put(MediaStore.Downloads.DISPLAY_NAME, "te4-login-screen.png");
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

            assertTrue(SDLActivity.showTextInput(0, 0, 1, 1));
            instrumentation.waitForIdleSync();

            Field textEditField = SDLActivity.class.getDeclaredField("mTextEdit");
            textEditField.setAccessible(true);
            final View textEdit = (View) textEditField.get(null);
            assertNotNull(textEdit);

            final InputConnection[] connection = new InputConnection[1];
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    connection[0] = textEdit.onCreateInputConnection(new EditorInfo());
                }
            });
            assertNotNull(connection[0]);

            final String offlineText = "OfflineImeCheck42";
            final boolean[] committed = new boolean[1];
            instrumentation.runOnMainSync(new Runnable() {
                @Override
                public void run() {
                    committed[0] = connection[0].commitText(offlineText, 1);
                }
            });
            assertTrue(committed[0]);
            assertEquals(offlineText, connection[0]
                    .getTextBeforeCursor(offlineText.length(), 0).toString());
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
