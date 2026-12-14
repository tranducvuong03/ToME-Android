package org.te4.android;

import android.content.ContentUris;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.libsdl.app.SDLActivity;

public final class TE4Activity extends SDLActivity {
    private static final long ALL_CONTROLS_TAP_TIMEOUT_MS = 500;

    private TextView installStatus;
    private TouchControls touchControls;
    private GameStorageManager storageManager;
    private GameDataInstaller gameDataInstaller;
    private boolean gameDataReady;
    private boolean nativeResumePending;
    private boolean threeFingerGestureActive;
    private boolean threeFingerGestureValid;
    private long threeFingerGestureStartTime;
    private float threeFingerGestureTouchSlop;
    private final Map<Integer, float[]> touchPointerStartPositions = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        storageManager = new GameStorageManager(this);
        storageManager.restoreState(savedInstanceState);
        storageManager.clearPreviousSaveSyncMarkers();
        gameDataInstaller = new GameDataInstaller(this);

        ParcelFileDescriptor logFile = null;
        boolean gameArchiveUpdateFailed = false;
        try {
            logFile = openPublicLogFile();
        } catch (IOException e) {
            Log.e("TE4", "Could not create public game log", e);
        } catch (SecurityException e) {
            Log.e("TE4", "Could not access public game log", e);
        }

        gameDataReady = gameDataInstaller.isInstalled();
        if (!gameDataReady) {
            gameDataInstaller.clearPreviousInstallError();
            new Thread(new Runnable() {
                @Override
                public void run() {
                    installGameData();
                }
            }, "TE4 game data installer").start();
        } else if (gameDataInstaller.needsArchiveUpdate()) {
            try {
                gameDataInstaller.updateGameArchives();
            } catch (IOException e) {
                Log.e("TE4", "Could not update bundled game files", e);
                gameArchiveUpdateFailed = true;
            } catch (SecurityException e) {
                Log.e("TE4", "Could not update bundled game files", e);
                gameArchiveUpdateFailed = true;
            }
        }
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        if (logFile != null) {
            try {
                if (!nativeRedirectLog(logFile.getFd())) {
                    Log.e("TE4", "Could not redirect native output to the public game log");
                } else {
                    Log.i("TE4", "Native log: Download/Tales of Maj'Eyal/te4_log.txt");
                }
            } finally {
                try {
                    logFile.close();
                } catch (IOException e) {
                    Log.e("TE4", "Could not close the public game log descriptor", e);
                }
            }
        }
        touchControls = new TouchControls(this);
        touchControls.create();
        storageManager.prepareInitialSaveSync();
        if (gameArchiveUpdateFailed) {
            Toast.makeText(this, "Could not update game files", Toast.LENGTH_LONG).show();
        }
        if (!gameDataInstaller.isInstalled()) {
            installStatus = touchControls.makeControl("Preparing game data…");
            FrameLayout.LayoutParams statusLayout = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(52), Gravity.CENTER);
            addContentView(installStatus, statusLayout);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        storageManager.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onPause() {
        if (touchControls != null) touchControls.clearTouchModifiers();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && touchControls != null) {
            touchControls.bringShortcutBarToFront();
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                resetThreeFingerGesture();
                threeFingerGestureStartTime = event.getEventTime();
                rememberTouchPointer(event, actionIndex);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                rememberTouchPointer(event, actionIndex);
                if (threeFingerGestureActive) {
                    threeFingerGestureValid = false;
                    return true;
                }
                if (event.getPointerCount() == 3) {
                    threeFingerGestureActive = true;
                    threeFingerGestureValid = true;
                    threeFingerGestureTouchSlop =
                            ViewConfiguration.get(this).getScaledTouchSlop();
                    MotionEvent cancel = MotionEvent.obtain(event);
                    try {
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                    } finally {
                        cancel.recycle();
                    }
                    return true;
                }
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_POINTER_UP:
                if (threeFingerGestureActive) {
                    if (!areTouchPointersWithinSlop(event)) {
                        threeFingerGestureValid = false;
                    }
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (threeFingerGestureActive) {
                    if (!areTouchPointersWithinSlop(event)) {
                        threeFingerGestureValid = false;
                    }
                    boolean toggleControls = threeFingerGestureValid
                            && event.getEventTime() - threeFingerGestureStartTime
                                    <= ALL_CONTROLS_TAP_TIMEOUT_MS;
                    resetThreeFingerGesture();
                    if (toggleControls && touchControls != null) touchControls.toggleHidden();
                    return true;
                }
                resetThreeFingerGesture();
                break;
            case MotionEvent.ACTION_CANCEL:
                boolean gestureWasActive = threeFingerGestureActive;
                resetThreeFingerGesture();
                if (gestureWasActive) return true;
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(event);
    }

    private void rememberTouchPointer(MotionEvent event, int pointerIndex) {
        touchPointerStartPositions.put(event.getPointerId(pointerIndex),
                new float[] { event.getX(pointerIndex), event.getY(pointerIndex) });
    }

    private boolean areTouchPointersWithinSlop(MotionEvent event) {
        for (int i = 0; i < event.getPointerCount(); i++) {
            float[] start = touchPointerStartPositions.get(event.getPointerId(i));
            if (start == null
                    || Math.abs(event.getX(i) - start[0]) > threeFingerGestureTouchSlop
                    || Math.abs(event.getY(i) - start[1]) > threeFingerGestureTouchSlop) {
                return false;
            }
        }
        return true;
    }

    private void resetThreeFingerGesture() {
        threeFingerGestureActive = false;
        threeFingerGestureValid = false;
        touchPointerStartPositions.clear();
    }

    @Override
    protected void resumeNativeThread() {
        if (!gameDataReady) {
            nativeResumePending = true;
            return;
        }
        nativeResumePending = false;
        super.resumeNativeThread();
    }

    @Override
    protected void pauseNativeThread() {
        nativeResumePending = false;
        super.pauseNativeThread();
    }

    private void markGameDataReady() {
        gameDataReady = true;
        if (nativeResumePending) {
            nativeResumePending = false;
            super.resumeNativeThread();
        }
    }

    @Override
    protected String[] getLibraries() {
        return new String[] { "SDL2", "main" };
    }

    @Override
    public void setOrientationBis(int width, int height, boolean resizable, String hint) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    private static native void nativeSendKey(int keycode);
    private static native void nativeSendKeyWithModifiers(
            int keycode, boolean control, boolean shift, boolean alt, boolean meta,
            int textCodePoint);
    private static native void nativeSetTouchModifiers(boolean control, boolean shift);
    private static native void nativeSendRightClick();
    private static native void nativeSendLeftClick();
    private static native void nativeSetTextInput(boolean enabled);
    private static native boolean nativeRedirectLog(int fd);

    void sendTouchKey(int keycode) {
        nativeSendKey(keycode);
    }

    void sendTouchKeyWithModifiers(
            int keycode, boolean control, boolean shift, boolean alt, boolean meta,
            int textCodePoint) {
        nativeSendKeyWithModifiers(
                keycode, control, shift, alt, meta, textCodePoint);
    }

    void setTouchModifiers(boolean control, boolean shift) {
        nativeSetTouchModifiers(control, shift);
    }

    void sendTouchRightClick() {
        nativeSendRightClick();
    }

    void sendTouchLeftClick() {
        nativeSendLeftClick();
    }

    void setTouchTextInput(boolean enabled) {
        nativeSetTextInput(enabled);
    }

    public void showGameTextInput() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                SDLActivity.showTextInput(0, 0, 1, 1);
            }
        });
    }

    void hideGameTextInput() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                setTouchTextInput(false);
                InputMethodManager inputMethodManager =
                        (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (inputMethodManager == null) {
                    Log.e("TE4", "Could not access the input method manager");
                    return;
                }
                View decorView = getWindow().getDecorView();
                if (decorView.getWindowToken() != null) {
                    inputMethodManager.hideSoftInputFromWindow(decorView.getWindowToken(), 0);
                }
            }
        });
    }

    void showAddonsManager() {
        storageManager.showAddonsManager();
    }

    void showSaveManager() {
        storageManager.showSaveManager();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        storageManager.onActivityResult(requestCode, resultCode, data);
    }

    public void setDlcButtonVisible(final boolean visible) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (touchControls != null) touchControls.setUtilityButtonsVisible(visible);
                if (visible) storageManager.startSaveBackupInBackground();
            }
        });
    }

    private ParcelFileDescriptor openPublicLogFile() throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w("TE4", "Public game logs require Android 10 or later");
            return null;
        }

        ContentResolver resolver = getContentResolver();
        Uri downloads = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String displayName = "te4_log.txt";
        String relativePath = Environment.DIRECTORY_DOWNLOADS + "/Tales of Maj'Eyal/";
        String selection = MediaStore.MediaColumns.DISPLAY_NAME + "=? AND "
                + MediaStore.MediaColumns.RELATIVE_PATH + "=?";
        String[] selectionArgs = { displayName, relativePath };
        Uri logUri = null;

        try (Cursor cursor = resolver.query(downloads,
                new String[] { MediaStore.MediaColumns._ID },
                selection, selectionArgs, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID));
                logUri = ContentUris.withAppendedId(downloads, id);
            }
        }

        if (logUri == null) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, displayName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath);
            logUri = resolver.insert(downloads, values);
        }
        if (logUri == null) {
            throw new IOException("MediaStore did not create the public game log");
        }

        ParcelFileDescriptor descriptor = resolver.openFileDescriptor(logUri, "rwt");
        if (descriptor == null) {
            throw new IOException("MediaStore did not open the public game log");
        }
        return descriptor;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void installGameData() {
        try {
            gameDataInstaller.install();
        } catch (IOException e) {
            Log.e("TE4", "Could not install Tales of Maj'Eyal game data", e);
            gameDataInstaller.recordInstallError();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (installStatus != null) {
                        installStatus.setText("Could not install game data");
                    }
                }
            });
            return;
        }

        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (installStatus != null) installStatus.setVisibility(View.GONE);
                markGameDataReady();
            }
        });
    }
}
