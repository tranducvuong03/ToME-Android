package org.te4.android;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

final class GameStorageManager {
    private static final int REQUEST_PUBLIC_STORAGE_TREE = 0x5448;
    private static final int STORAGE_ACTION_INITIAL_SYNC = 1;
    private static final int STORAGE_ACTION_ADDONS = 2;
    private static final int STORAGE_ACTION_SAVE_MANAGER = 3;
    private static final String PUBLIC_STORAGE_TREE_URI = "public_storage_tree_uri";
    private static final String INITIAL_STORAGE_PICKER_SKIPPED = "initial_storage_picker_skipped";
    private static final String SAVE_SYNC_READY_MARKER = ".te4-save-sync-ready";
    private static final String SAVE_SYNC_ERROR_MARKER = ".te4-save-sync-error";

    private final TE4Activity activity;
    private final SafStorage safStorage;
    private AlertDialog saveImportProgress;
    private boolean saveSyncInProgress;
    private int pendingStorageAction;

    GameStorageManager(TE4Activity activity) {
        this.activity = activity;
        safStorage = new SafStorage(activity.getContentResolver(), activity.getFilesDir());
    }

    void restoreState(Bundle savedInstanceState) {
        if (savedInstanceState != null) {
            pendingStorageAction = savedInstanceState.getInt("pending_storage_action");
        }
    }

    void saveState(Bundle outState) {
        outState.putInt("pending_storage_action", pendingStorageAction);
    }

    void clearPreviousSaveSyncMarkers() {
        File readyMarker = new File(activity.getFilesDir(), SAVE_SYNC_READY_MARKER);
        if (readyMarker.exists() && !readyMarker.delete()) {
            Log.e("TE4", "Could not clear previous save synchronization marker");
        }
        File errorMarker = new File(activity.getFilesDir(), SAVE_SYNC_ERROR_MARKER);
        if (errorMarker.exists() && !errorMarker.delete()) {
            Log.e("TE4", "Could not clear previous save synchronization error");
        }
    }

    void prepareInitialSaveSync() {
        if (getPublicStorageTree() != null) {
            startInitialSaveSync();
            return;
        }
        if (pendingStorageAction != 0) return;
        if (!activity.getSharedPreferences("te4_controls", TE4Activity.MODE_PRIVATE)
                .getBoolean(INITIAL_STORAGE_PICKER_SKIPPED, false)) {
            requestPublicStorageTree(STORAGE_ACTION_INITIAL_SYNC);
        } else {
            markSaveSyncReady();
        }
    }

    void showAddonsManager() {
        Uri storageTree = getPublicStorageTree();
        if (storageTree == null) {
            requestPublicStorageTree(STORAGE_ACTION_ADDONS);
            return;
        }
        try {
            safStorage.ensureAddonsFolderExists(storageTree);
        } catch (IOException e) {
            Log.e("TE4", "Could not create the add-ons folder", e);
            Toast.makeText(activity, "Could not create the add-ons folder",
                    Toast.LENGTH_LONG).show();
            return;
        } catch (SecurityException e) {
            Log.e("TE4", "Could not access the add-ons folder", e);
            Toast.makeText(activity, "Could not access the add-ons folder",
                    Toast.LENGTH_LONG).show();
            return;
        }

        String message = "Put DLC archives (.teaac) and add-on archives (.teaa) in the "
                + "addons subfolder of the shared folder you selected. Tap Import Add-ons "
                + "to copy packages "
                + "into the game. Restart the game afterward to load them.";

        new AlertDialog.Builder(activity)
                .setTitle("Add-ons folder")
                .setMessage(message)
                .setPositiveButton("Import Add-ons", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        startAddonsImport();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    void showSaveManager() {
        Uri storageTree = getPublicStorageTree();
        if (storageTree == null) {
            requestPublicStorageTree(STORAGE_ACTION_SAVE_MANAGER);
            return;
        }

        try {
            safStorage.ensureSaveFolderExists(storageTree);
        } catch (IOException e) {
            Log.e("TE4", "Could not create the save folder", e);
            Toast.makeText(activity, "Could not create the save folder",
                    Toast.LENGTH_LONG).show();
            return;
        } catch (SecurityException e) {
            Log.e("TE4", "Could not access the save folder", e);
            Toast.makeText(activity, "Could not access the save folder",
                    Toast.LENGTH_LONG).show();
            return;
        }

        new AlertDialog.Builder(activity)
                .setTitle("Game saves")
                .setMessage("The save subfolder of your selected shared folder contains "
                        + "backups. Saves are backed up when you return to the main menu and "
                        + "restored when the game starts. Copy saves here to restore them. "
                        + "Import replaces files with matching names.")
                .setPositiveButton("Import Saves", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        startSaveImportInBackground();
                    }
                })
                .setNeutralButton("Back Up Now", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        startSaveBackupInBackground();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQUEST_PUBLIC_STORAGE_TREE) return;

        int action = pendingStorageAction;
        pendingStorageAction = 0;
        if (resultCode != activity.RESULT_OK || data == null || data.getData() == null) {
            handleStorageTreeSelectionCanceled(action);
            return;
        }

        Uri treeUri = data.getData();
        int grantFlags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        int requiredFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if (grantFlags != requiredFlags) {
            Log.e("TE4", "The selected folder did not grant read and write access");
            handleStorageTreeSelectionFailed(action);
            return;
        }
        try {
            activity.getContentResolver().takePersistableUriPermission(treeUri, grantFlags);
            boolean saved = activity.getSharedPreferences(
                    "te4_controls", TE4Activity.MODE_PRIVATE).edit()
                    .putString(PUBLIC_STORAGE_TREE_URI, treeUri.toString())
                    .remove(INITIAL_STORAGE_PICKER_SKIPPED)
                    .commit();
            if (!saved) throw new IOException("Could not save folder access");
        } catch (SecurityException e) {
            Log.e("TE4", "Could not retain access to the selected folder", e);
            handleStorageTreeSelectionFailed(action);
            return;
        } catch (IOException e) {
            Log.e("TE4", "Could not remember the selected folder", e);
            handleStorageTreeSelectionFailed(action);
            return;
        }

        switch (action) {
            case STORAGE_ACTION_INITIAL_SYNC:
                startInitialSaveSync();
                break;
            case STORAGE_ACTION_ADDONS:
                showAddonsManager();
                break;
            case STORAGE_ACTION_SAVE_MANAGER:
                showSaveManager();
                break;
            default:
                Log.e("TE4", "Folder was selected without a pending storage action");
                break;
        }
    }

    void startSaveBackupInBackground() {
        final Uri storageTree = getPublicStorageTree();
        if (storageTree == null) return;
        if (!beginSaveSync()) {
            Toast.makeText(activity, "Save synchronization is already running",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri saveFolder = safStorage.ensureSaveFolderExists(storageTree);
                    int copied = safStorage.syncSaveDirectoryToTree(getPrivateSaveFolder(),
                            storageTree, saveFolder, false);
                    Log.i("TE4", "Backed up " + copied + " game save file(s)");
                } catch (IOException e) {
                    Log.e("TE4", "Could not back up game saves", e);
                    showSaveSyncError("Could not back up game saves");
                } catch (SecurityException e) {
                    Log.e("TE4", "Could not access the selected save folder", e);
                    showSaveSyncError("Could not access the save folder");
                } finally {
                    endSaveSync();
                }
            }
        }, "TE4 save backup").start();
    }

    private void startInitialSaveSync() {
        final Uri storageTree = getPublicStorageTree();
        if (storageTree == null) {
            markSaveSyncReady();
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri saveFolder = safStorage.ensureSaveFolderExists(storageTree);
                    int imported = safStorage.syncSaveDirectoryFromTree(
                            storageTree, saveFolder, getPrivateSaveFolder(), false);
                    Log.i("TE4", "Restored " + imported + " save file(s) from public storage");
                } catch (IOException e) {
                    Log.e("TE4", "Could not restore game saves", e);
                    showSaveSyncError("Could not restore game saves");
                } catch (SecurityException e) {
                    Log.e("TE4", "Could not access the public save folder", e);
                    showSaveSyncError("Could not access the save folder");
                } finally {
                    markSaveSyncReady();
                }
            }
        }, "TE4 save restore").start();
    }

    private void markSaveSyncReady() {
        File marker = new File(activity.getFilesDir(), SAVE_SYNC_READY_MARKER);
        try {
            if (!marker.exists() && !marker.createNewFile()) {
                throw new IOException("Could not create save synchronization marker");
            }
        } catch (IOException e) {
            Log.e("TE4", "Could not mark save synchronization as ready", e);
            showSaveSyncError("Could not prepare game saves");
            try {
                new FileOutputStream(
                        new File(activity.getFilesDir(), SAVE_SYNC_ERROR_MARKER)).close();
            } catch (IOException markerError) {
                Log.e("TE4", "Could not record save synchronization failure", markerError);
            }
        }
    }

    private File getPrivateSaveFolder() {
        return new File(activity.getFilesDir(), ".t-engine/4.0/tome/save");
    }

    private void startAddonsImport() {
        Uri storageTree = getPublicStorageTree();
        if (storageTree == null) {
            requestPublicStorageTree(STORAGE_ACTION_ADDONS);
            return;
        }
        importAddonsInBackground(storageTree);
    }

    private void requestPublicStorageTree(final int action) {
        new AlertDialog.Builder(activity)
                .setTitle("Choose shared game folder")
                .setMessage("Select your existing Tales of Maj'Eyal folder if available. "
                        + "The game will use or create its save and addons subfolders there. "
                        + "If it does not exist, create a dedicated folder in Files first. "
                        + "You can skip this now and grant folder access later from SAVE or ADDONS.")
                .setPositiveButton("Choose folder", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
                        pendingStorageAction = action;
                        try {
                            activity.startActivityForResult(intent, REQUEST_PUBLIC_STORAGE_TREE);
                        } catch (ActivityNotFoundException e) {
                            pendingStorageAction = 0;
                            Log.e("TE4", "No folder picker is available", e);
                            Toast.makeText(activity, "Could not open the folder picker",
                                    Toast.LENGTH_LONG).show();
                            handleStorageTreeSelectionFailed(action);
                        }
                    }
                })
                .setNegativeButton(action == STORAGE_ACTION_INITIAL_SYNC ? "Skip" : "Cancel",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                handleStorageTreeSelectionCanceled(action);
                            }
                        })
                .show();
    }

    private void handleStorageTreeSelectionCanceled(int action) {
        if (action == STORAGE_ACTION_INITIAL_SYNC) {
            activity.getSharedPreferences("te4_controls", TE4Activity.MODE_PRIVATE).edit()
                    .putBoolean(INITIAL_STORAGE_PICKER_SKIPPED, true).apply();
            markSaveSyncReady();
        } else {
            Toast.makeText(activity, "Folder selection canceled", Toast.LENGTH_SHORT).show();
        }
    }

    private void handleStorageTreeSelectionFailed(int action) {
        if (action == STORAGE_ACTION_INITIAL_SYNC) {
            activity.getSharedPreferences("te4_controls", TE4Activity.MODE_PRIVATE).edit()
                    .putBoolean(INITIAL_STORAGE_PICKER_SKIPPED, true).apply();
            markSaveSyncReady();
        }
        Toast.makeText(activity, "Could not access the selected folder", Toast.LENGTH_LONG).show();
    }

    private Uri getPublicStorageTree() {
        android.content.SharedPreferences preferences =
                activity.getSharedPreferences("te4_controls", TE4Activity.MODE_PRIVATE);
        String storedUri = preferences.getString(PUBLIC_STORAGE_TREE_URI, null);
        if (storedUri == null) return null;

        Uri treeUri = Uri.parse(storedUri);
        for (UriPermission permission
                : activity.getContentResolver().getPersistedUriPermissions()) {
            if (treeUri.equals(permission.getUri())
                    && permission.isReadPermission()
                    && permission.isWritePermission()) {
                return treeUri;
            }
        }

        Log.w("TE4", "Saved folder access is no longer available");
        preferences.edit().remove(PUBLIC_STORAGE_TREE_URI).apply();
        return null;
    }

    private void importAddonsInBackground(final Uri treeUri) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri addonsFolder = safStorage.ensureAddonsFolderExists(treeUri);
                    final int imported = safStorage.importAddonArchives(treeUri, addonsFolder);
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            showAddonImportResult(imported, true);
                        }
                    });
                } catch (IOException e) {
                    Log.e("TE4", "Could not import add-on archives", e);
                    showAddonImportError("Could not import add-on files");
                } catch (SecurityException e) {
                    Log.e("TE4", "Could not access the selected add-ons folder", e);
                    showAddonImportError("Could not access the add-ons folder");
                }
            }
        }, "TE4 add-on importer").start();
    }

    private void showAddonImportError(final String message) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void startSaveImportInBackground() {
        final Uri storageTree = getPublicStorageTree();
        if (storageTree == null) {
            requestPublicStorageTree(STORAGE_ACTION_SAVE_MANAGER);
            return;
        }
        if (!beginSaveSync()) {
            Toast.makeText(activity, "Save synchronization is already running",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        saveImportProgress = new AlertDialog.Builder(activity)
                .setMessage("Importing saves…")
                .setCancelable(false)
                .create();
        saveImportProgress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    Uri saveFolder = safStorage.ensureSaveFolderExists(storageTree);
                    int imported = safStorage.syncSaveDirectoryFromTree(
                            storageTree, saveFolder, getPrivateSaveFolder(), true);
                    final String message = imported == 0
                            ? "No save files found in the save folder"
                            : "Imported " + imported + " save file(s)";
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            finishSaveImportProgress();
                            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (IOException e) {
                    Log.e("TE4", "Could not import game saves", e);
                    showSaveSyncError("Could not import game saves");
                } catch (SecurityException e) {
                    Log.e("TE4", "Could not access the selected save folder", e);
                    showSaveSyncError("Could not access the save folder");
                } finally {
                    endSaveSync();
                }
            }
        }, "TE4 save import").start();
    }

    private synchronized boolean beginSaveSync() {
        if (saveSyncInProgress) return false;
        saveSyncInProgress = true;
        return true;
    }

    private synchronized void endSaveSync() {
        saveSyncInProgress = false;
    }

    private void showSaveSyncError(final String message) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                finishSaveImportProgress();
                Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void finishSaveImportProgress() {
        if (saveImportProgress != null) {
            if (saveImportProgress.isShowing()) saveImportProgress.dismiss();
            saveImportProgress = null;
        }
    }

    private void showAddonImportResult(int imported, boolean needsRestart) {
        if (imported == 0) {
            Toast.makeText(activity, "No new .teaac or .teaa archives found",
                    Toast.LENGTH_LONG).show();
        } else {
            String message = "Imported " + imported + " add-on package(s)";
            if (needsRestart) message += "; restart the game to load them";
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
        }
    }
}
