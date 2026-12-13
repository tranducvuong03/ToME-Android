package org.te4.android;

import android.content.Context;
import android.content.res.AssetManager;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

final class GameDataInstaller {
    private static final String DATA_INSTALLED_MARKER = ".te4-data-installed";
    private static final String DATA_INSTALL_ERROR_MARKER = ".te4-data-install-error";
    private static final String GAME_ARCHIVE_UPDATE_MARKER =
            ".te4-game-archives-update-v13";

    private final Context context;

    GameDataInstaller(Context context) {
        this.context = context;
    }

    boolean isInstalled() {
        return new File(context.getFilesDir(), DATA_INSTALLED_MARKER).isFile();
    }

    boolean needsArchiveUpdate() {
        return !new File(context.getFilesDir(), GAME_ARCHIVE_UPDATE_MARKER).isFile();
    }

    void clearPreviousInstallError() {
        File errorMarker = new File(context.getFilesDir(), DATA_INSTALL_ERROR_MARKER);
        if (errorMarker.exists() && !errorMarker.delete()) {
            Log.e("TE4", "Could not clear previous game data installation error");
        }
    }

    void install() throws IOException {
        copyAssetTree(context.getAssets(), "bootstrap",
                new File(context.getFilesDir(), "bootstrap"));
        copyAssetTree(context.getAssets(), "game",
                new File(context.getFilesDir(), "game"));
        File gameArchiveMarker = new File(context.getFilesDir(), GAME_ARCHIVE_UPDATE_MARKER);
        if (!gameArchiveMarker.isFile() && !gameArchiveMarker.createNewFile()) {
            throw new IOException("Could not record the game archive version");
        }
        File marker = new File(context.getFilesDir(), DATA_INSTALLED_MARKER);
        if (!marker.createNewFile()) {
            throw new IOException("Could not create game data marker");
        }
    }

    void recordInstallError() {
        try {
            new FileOutputStream(
                    new File(context.getFilesDir(), DATA_INSTALL_ERROR_MARKER)).close();
        } catch (IOException e) {
            Log.e("TE4", "Could not record game data installation failure", e);
        }
    }

    void updateGameArchives() throws IOException {
        replaceBundledAsset("game/engines/te4-1.7.6.teae",
                new File(context.getFilesDir(), "game/engines/te4-1.7.6.teae"),
                "te4-1.7.6.teae.tmp");
        replaceBundledAsset("game/modules/boot-te4-1.7.6.team",
                new File(context.getFilesDir(), "game/modules/boot-te4-1.7.6.team"),
                "boot-te4-1.7.6.team.tmp");
        replaceBundledAsset("game/modules/tome-1.7.6.team",
                new File(context.getFilesDir(), "game/modules/tome-1.7.6.team"),
                "tome-1.7.6.team.tmp");
        replaceBundledAsset("game/modules/tome-1.7.6-gfx.team",
                new File(context.getFilesDir(), "game/modules/tome-1.7.6-gfx.team"),
                "tome-1.7.6-gfx.team.tmp");
        replaceBundledAsset("game/addons/tome-android-port.teaa",
                new File(context.getFilesDir(), "game/addons/tome-android-port.teaa"),
                "tome-android-port.teaa.tmp");
        replaceBundledAsset("game/addons/boot-android-keyboard.teaa",
                new File(context.getFilesDir(), "game/addons/boot-android-keyboard.teaa"),
                "boot-android-keyboard.teaa.tmp");
        replaceBundledAsset("game/profile-thread/init.lua",
                new File(context.getFilesDir(), "game/profile-thread/init.lua"),
                "profile-thread-init.lua.tmp");
        replaceBundledAsset("game/profile-thread/Client.lua",
                new File(context.getFilesDir(), "game/profile-thread/Client.lua"),
                "profile-thread-client.lua.tmp");
        replaceBundledAsset("game/profile-thread/UserChat.lua",
                new File(context.getFilesDir(), "game/profile-thread/UserChat.lua"),
                "profile-thread-user-chat.lua.tmp");
        File marker = new File(context.getFilesDir(), GAME_ARCHIVE_UPDATE_MARKER);
        if (!marker.createNewFile() && !marker.isFile()) {
            throw new IOException("Could not record the game archive update");
        }
    }

    private void replaceBundledAsset(String assetPath, File destination, String temporaryName)
            throws IOException {
        File temporaryAsset = new File(destination.getParentFile(), temporaryName);
        try {
            if (temporaryAsset.exists() && !temporaryAsset.delete()) {
                throw new IOException("Could not clear an incomplete game file update");
            }
            copyAssetTree(context.getAssets(), assetPath, temporaryAsset);
            if (!temporaryAsset.isFile() || temporaryAsset.length() == 0) {
                throw new IOException("Updated game file is empty: " + assetPath);
            }
            try {
                Os.rename(temporaryAsset.getAbsolutePath(), destination.getAbsolutePath());
            } catch (ErrnoException e) {
                throw new IOException("Could not replace game file: " + assetPath, e);
            }
        } finally {
            if (temporaryAsset.exists() && !temporaryAsset.delete()) {
                Log.e("TE4", "Could not remove temporary game file " + temporaryName);
            }
        }
    }

    private static void copyAssetTree(AssetManager assets, String assetPath, File destination)
            throws IOException {
        String[] children = assets.list(assetPath);
        if (children != null && children.length > 0) {
            if (!destination.isDirectory() && !destination.mkdirs()) {
                throw new IOException("Could not create " + destination);
            }
            for (String child : children) {
                copyAssetTree(assets, assetPath + "/" + child, new File(destination, child));
            }
            return;
        }

        File parent = destination.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Could not create " + parent);
        }
        try (InputStream input = assets.open(assetPath);
             FileOutputStream output = new FileOutputStream(destination)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        }
    }
}
