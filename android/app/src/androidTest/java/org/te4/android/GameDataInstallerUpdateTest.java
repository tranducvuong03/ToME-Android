package org.te4.android;

import android.content.Context;
import android.content.ContextWrapper;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.io.InputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class GameDataInstallerUpdateTest {
    @Test
    public void updatesInstalledArchivesFromPreviousMarker() throws Exception {
        final Context baseContext = InstrumentationRegistry.getInstrumentation()
                .getTargetContext();
        final File filesDirectory = new File(baseContext.getCacheDir(),
                "archive-update-test-" + System.nanoTime());
        assertTrue(filesDirectory.mkdir());

        try {
            File previousMarker = new File(filesDirectory, ".te4-game-archives-update-v13");
            assertTrue(previousMarker.createNewFile());

            Context isolatedContext = new ContextWrapper(baseContext) {
                @Override
                public File getFilesDir() {
                    return filesDirectory;
                }
            };
            GameDataInstaller installer = new GameDataInstaller(isolatedContext);

            assertTrue(installer.needsArchiveUpdate());
            installer.updateGameArchives();
            assertFalse(installer.needsArchiveUpdate());
            File addon = new File(filesDirectory, "game/addons/tome-android-port.teaa");
            assertTrue(addon.isFile());
            assertTrue(addon.length() > 0);
            File bootAddon = new File(filesDirectory, "game/addons/boot-android-keyboard.teaa");
            assertTrue(bootAddon.isFile());
            assertTrue(bootAddon.length() > 0);
            try (ZipFile archive = new ZipFile(bootAddon)) {
                ZipEntry init = archive.getEntry("init.lua");
                assertTrue(init != null);
                try (InputStream input = archive.getInputStream(init)) {
                    byte[] contents = new byte[(int) init.getSize()];
                    int offset = 0;
                    while (offset < contents.length) {
                        int count = input.read(contents, offset, contents.length - offset);
                        assertTrue(count > 0);
                        offset += count;
                    }
                    String metadata = new String(contents, StandardCharsets.UTF_8);
                    assertTrue(metadata.contains("weight = 100"));
                }
            }
        } finally {
            deleteRecursively(filesDirectory);
        }
    }

    private static void deleteRecursively(File file) throws IOException {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (file.exists() && !file.delete()) {
            throw new IOException("Could not remove test file " + file);
        }
    }
}
