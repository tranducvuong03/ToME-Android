package org.te4.android;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class SafStorage {
    private static final String SAVE_FOLDER_GUIDE = "Copy game saves into this folder.txt";
    private static final String ADDONS_FOLDER_GUIDE =
            "Place .teaac DLC and .teaa add-on files here.txt";

    private final ContentResolver contentResolver;
    private final File filesDirectory;

    SafStorage(ContentResolver contentResolver, File filesDirectory) {
        this.contentResolver = contentResolver;
        this.filesDirectory = filesDirectory;
    }

    Uri getTreeRootDocument(Uri treeUri) throws IOException {
        try {
            String documentId = DocumentsContract.getTreeDocumentId(treeUri);
            return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid shared game folder", e);
        }
    }

    Uri ensureSaveFolderExists(Uri treeUri) throws IOException {
        Uri folder = ensureDirectory(treeUri, getTreeRootDocument(treeUri), "save");
        ensureGuideFile(treeUri, folder, SAVE_FOLDER_GUIDE,
                "Copy saved character folders here. They are imported when the game starts "
                        + "and backed up when you return to the main menu.\n");
        return folder;
    }

    Uri ensureAddonsFolderExists(Uri treeUri) throws IOException {
        Uri folder = ensureDirectory(treeUri, getTreeRootDocument(treeUri), "addons");
        ensureGuideFile(treeUri, folder, ADDONS_FOLDER_GUIDE,
                "Put .teaac DLC and .teaa add-on archives in this folder.\n");
        return folder;
    }

    int syncSaveDirectoryFromTree(Uri treeUri, Uri sourceDirectory,
            File destinationDirectory, boolean overwrite) throws IOException {
        if (!destinationDirectory.isDirectory() && !destinationDirectory.mkdirs()) {
            throw new IOException("Could not create " + destinationDirectory);
        }
        int copied = 0;
        for (SafEntry entry : listEntries(treeUri, sourceDirectory)) {
            if (SAVE_FOLDER_GUIDE.equals(entry.name)) continue;
            copied += syncSafEntryToFile(treeUri, entry,
                    new File(destinationDirectory, entry.name), overwrite);
        }
        return copied;
    }

    int syncSaveDirectoryToTree(File sourceDirectory, Uri treeUri,
            Uri destinationDirectory, boolean overwrite) throws IOException {
        if (!sourceDirectory.isDirectory()) return 0;
        File[] entries = sourceDirectory.listFiles();
        if (entries == null) throw new IOException("Could not list " + sourceDirectory);
        int copied = 0;
        for (File entry : entries) {
            copied += syncFileEntryToSaf(entry, treeUri, destinationDirectory, overwrite);
        }
        return copied;
    }

    int importAddonArchives(Uri treeUri, Uri publicAddonsFolder) throws IOException {
        if (!new File(filesDirectory, ".te4-data-installed").isFile()) {
            throw new IOException("Game data is not installed yet");
        }
        File addonsDirectory = new File(filesDirectory, "game/addons");
        if (!addonsDirectory.isDirectory() && !addonsDirectory.mkdirs()) {
            throw new IOException("Could not create the game addon directory");
        }

        int imported = 0;
        for (SafEntry file : listEntries(treeUri, publicAddonsFolder)) {
            if (file.isDirectory() || !isAddonArchive(file.name)) continue;
            InputStream input = contentResolver.openInputStream(file.uri);
            if (input == null) throw new IOException("Could not read add-on file " + file.name);
            if (importAddonArchive(addonsDirectory, file.name, file.size,
                    file.lastModified, input)) {
                imported++;
            }
        }
        return imported;
    }

    private List<SafEntry> listEntries(Uri treeUri, Uri directoryUri) throws IOException {
        final String documentId;
        try {
            documentId = DocumentsContract.getDocumentId(directoryUri);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid shared game folder", e);
        }
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId);
        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
        };
        ArrayList<SafEntry> entries = new ArrayList<>();
        try (Cursor cursor = contentResolver.query(
                childrenUri, projection, null, null, null)) {
            if (cursor == null) throw new IOException("Could not list the selected folder");
            int idColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID);
            int nameColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME);
            int mimeColumn = cursor.getColumnIndexOrThrow(
                    DocumentsContract.Document.COLUMN_MIME_TYPE);
            int sizeColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
            int modifiedColumn =
                    cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
            while (cursor.moveToNext()) {
                String childId = cursor.getString(idColumn);
                String name = cursor.getString(nameColumn);
                String mimeType = cursor.getString(mimeColumn);
                if (childId == null || !isSafeDocumentName(name)) {
                    throw new IOException("The selected folder returned an invalid entry");
                }
                long size = sizeColumn < 0 || cursor.isNull(sizeColumn)
                        ? -1 : cursor.getLong(sizeColumn);
                long modified = modifiedColumn < 0 || cursor.isNull(modifiedColumn)
                        ? 0 : cursor.getLong(modifiedColumn);
                Uri childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId);
                entries.add(new SafEntry(childUri, name, mimeType, size, modified));
            }
        }
        return entries;
    }

    private boolean isSafeDocumentName(String name) {
        return name != null && !name.isEmpty() && !".".equals(name) && !"..".equals(name)
                && !name.contains("/") && !name.contains("\\");
    }

    private SafEntry findEntry(Uri treeUri, Uri directoryUri, String name)
            throws IOException {
        for (SafEntry entry : listEntries(treeUri, directoryUri)) {
            if (name.equals(entry.name)) return entry;
        }
        return null;
    }

    private Uri ensureDirectory(Uri treeUri, Uri parentUri, String name) throws IOException {
        SafEntry existing = findEntry(treeUri, parentUri, name);
        if (existing != null) {
            if (!existing.isDirectory()) {
                throw new IOException("A file conflicts with the folder " + name);
            }
            return existing.uri;
        }
        Uri created = DocumentsContract.createDocument(contentResolver, parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR, name);
        if (created == null) throw new IOException("Could not create folder " + name);
        try {
            return DocumentsContract.buildDocumentUriUsingTree(
                    treeUri, DocumentsContract.getDocumentId(created));
        } catch (IllegalArgumentException e) {
            throw new IOException("Could not access the created folder " + name, e);
        }
    }

    private void ensureGuideFile(Uri treeUri, Uri directoryUri, String name, String contents)
            throws IOException {
        SafEntry guide = findEntry(treeUri, directoryUri, name);
        Uri guideUri;
        if (guide == null) {
            guideUri = DocumentsContract.createDocument(contentResolver, directoryUri,
                    "text/plain", name);
            if (guideUri == null) throw new IOException("Could not create " + name);
        } else {
            if (guide.isDirectory()) throw new IOException("A folder conflicts with " + name);
            if (guide.size > 0) return;
            guideUri = guide.uri;
        }

        OutputStream output = contentResolver.openOutputStream(guideUri, "wt");
        if (output == null) throw new IOException("Could not write " + name);
        try (OutputStream stream = output) {
            stream.write(contents.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private int syncSafEntryToFile(Uri treeUri, SafEntry source, File destination,
            boolean overwrite) throws IOException {
        if (source.isDirectory()) {
            if (destination.exists() && !destination.isDirectory()) {
                throw new IOException("Save file conflicts with a directory: " + destination);
            }
            if (!destination.isDirectory() && !destination.mkdirs()) {
                throw new IOException("Could not create " + destination);
            }
            int copied = 0;
            for (SafEntry entry : listEntries(treeUri, source.uri)) {
                copied += syncSafEntryToFile(treeUri, entry,
                        new File(destination, entry.name), overwrite);
            }
            return copied;
        }
        if (destination.exists() && !destination.isFile()) {
            throw new IOException("Save directory conflicts with a file: " + destination);
        }
        if (!overwrite && destination.isFile()) {
            long destinationModified = destination.lastModified();
            if (source.lastModified > 0 && destinationModified > 0) {
                boolean newer = source.lastModified > destinationModified;
                boolean sameTimeDifferentSize = source.lastModified == destinationModified
                        && source.size >= 0 && source.size != destination.length();
                if (!newer && !sameTimeDifferentSize) return 0;
            }
        }

        copySafFileToPrivate(source, destination);
        return 1;
    }

    private void copySafFileToPrivate(SafEntry source, File destination) throws IOException {
        File temporary = File.createTempFile(
                "te4-save-", ".tmp", destination.getParentFile());
        try {
            InputStream input = contentResolver.openInputStream(source.uri);
            if (input == null) throw new IOException("Could not read save file " + source.name);
            try (InputStream stream = input;
                 FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[32 * 1024];
                int count;
                while ((count = stream.read(buffer)) != -1) output.write(buffer, 0, count);
            }
            if (source.size >= 0 && temporary.length() != source.size) {
                throw new IOException("Save file size changed while copying: " + source.name);
            }
            try {
                Os.rename(temporary.getAbsolutePath(), destination.getAbsolutePath());
            } catch (ErrnoException e) {
                throw new IOException("Could not install save file: " + destination.getName(), e);
            }
            if (source.lastModified > 0) destination.setLastModified(source.lastModified);
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                Log.e("TE4", "Could not remove temporary save copy " + temporary.getName());
            }
        }
    }

    private int syncFileEntryToSaf(File source, Uri treeUri, Uri destinationDirectory,
            boolean overwrite) throws IOException {
        SafEntry existing = findEntry(treeUri, destinationDirectory, source.getName());
        if (source.isDirectory()) {
            if (existing != null && !existing.isDirectory()) {
                throw new IOException("Save file conflicts with a directory: " + source.getName());
            }
            Uri childDirectory = existing == null
                    ? ensureDirectory(treeUri, destinationDirectory, source.getName())
                    : existing.uri;
            File[] entries = source.listFiles();
            if (entries == null) throw new IOException("Could not list " + source);
            int copied = 0;
            for (File entry : entries) {
                copied += syncFileEntryToSaf(entry, treeUri, childDirectory, overwrite);
            }
            return copied;
        }
        if (!source.isFile()) throw new IOException("Unsupported save entry: " + source);
        if (existing != null && existing.isDirectory()) {
            throw new IOException("Save directory conflicts with a file: " + source.getName());
        }
        if (!overwrite && existing != null) {
            long sourceModified = source.lastModified();
            if (sourceModified > 0 && existing.lastModified > 0) {
                boolean newer = sourceModified > existing.lastModified;
                boolean sameTimeDifferentSize = sourceModified == existing.lastModified
                        && existing.size >= 0 && source.length() != existing.size;
                if (!newer && !sameTimeDifferentSize) return 0;
            }
        }

        Uri destination = existing == null
                ? DocumentsContract.createDocument(contentResolver, destinationDirectory,
                        "application/octet-stream", source.getName())
                : existing.uri;
        if (destination == null) {
            throw new IOException("Could not create save file " + source.getName());
        }
        long sourceSize = source.length();
        long copied = 0;
        try (InputStream input = new FileInputStream(source)) {
            OutputStream output = contentResolver.openOutputStream(destination, "wt");
            if (output == null) {
                throw new IOException("Could not write save file " + source.getName());
            }
            try (OutputStream stream = output) {
                byte[] buffer = new byte[32 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    stream.write(buffer, 0, count);
                    copied += count;
                }
            }
        }
        if (copied != sourceSize || source.length() != sourceSize) {
            throw new IOException("Save file changed while being copied: " + source.getName());
        }
        return 1;
    }

    private boolean importAddonArchive(File addonsDirectory, String name, long sourceSize,
            long sourceModified, InputStream input) throws IOException {
        File destination = new File(addonsDirectory, name);
        File temporary = new File(addonsDirectory, name + ".import.tmp");
        try (InputStream source = input) {
            if (destination.isFile()
                    && (sourceSize < 0 || destination.length() == sourceSize)
                    && (sourceModified <= 0 || destination.lastModified() >= sourceModified)) {
                return false;
            }
            if (temporary.exists() && !temporary.delete()) {
                throw new IOException("Could not remove an incomplete add-on import");
            }
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[32 * 1024];
                int count;
                while ((count = source.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            }
            if (sourceSize >= 0 && temporary.length() != sourceSize) {
                throw new IOException("Add-on archive size mismatch: " + name);
            }
            try {
                Os.rename(temporary.getAbsolutePath(), destination.getAbsolutePath());
            } catch (ErrnoException e) {
                throw new IOException("Could not install add-on archive: " + name, e);
            }
            if (sourceModified > 0) destination.setLastModified(sourceModified);
            return true;
        } finally {
            if (temporary.exists() && !temporary.delete()) {
                Log.e("TE4", "Could not remove temporary add-on archive " + name);
            }
        }
    }

    private boolean isAddonArchive(String name) {
        return name != null && !name.contains("/") && !name.contains("\\")
                && (name.toLowerCase(Locale.ROOT).endsWith(".teaac")
                        || name.toLowerCase(Locale.ROOT).endsWith(".teaa"));
    }

    private static final class SafEntry {
        final Uri uri;
        final String name;
        final String mimeType;
        final long size;
        final long lastModified;

        SafEntry(Uri uri, String name, String mimeType, long size, long lastModified) {
            this.uri = uri;
            this.name = name;
            this.mimeType = mimeType;
            this.size = size;
            this.lastModified = lastModified;
        }

        boolean isDirectory() {
            return DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType);
        }
    }
}
