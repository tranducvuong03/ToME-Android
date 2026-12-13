package org.te4.android;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.libsdl.app.SDLActivity;
import org.junit.Test;
import org.junit.runner.RunWith;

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
