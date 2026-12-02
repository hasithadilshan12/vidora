package com.vidora.player.download;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.documentfile.provider.DocumentFile;

import com.vidora.player.data.Prefs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class DownloadStorage {

    private DownloadStorage() {
    }

    /**
     * Copies a finished temporary file into the user's download destination and
     * returns a readable URI string.
     */
    public static String save(Context context, File temp, String fileName, String mimeType)
            throws IOException {
        String safDir = Prefs.getDownloadDir();
        if (safDir != null && !safDir.isEmpty()) {
            try {
                String uri = saveToSaf(context, safDir, temp, fileName, mimeType);
                if (uri != null) return uri;
            } catch (Exception ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                return saveToMediaStore(context, temp, fileName, mimeType);
            } catch (Exception ignored) {
            }
        }
        return saveToAppFolder(context, temp, fileName);
    }

    private static String saveToSaf(Context context, String treeUri, File temp, String fileName,
                                    String mimeType) throws IOException {
        DocumentFile directory = DocumentFile.fromTreeUri(context, Uri.parse(treeUri));
        if (directory == null || !directory.canWrite()) return null;
        DocumentFile file = directory.createFile(mimeType, fileName);
        if (file == null) return null;
        try (OutputStream out = context.getContentResolver().openOutputStream(file.getUri());
             InputStream in = new java.io.FileInputStream(temp)) {
            if (out == null) return null;
            copy(in, out);
        }
        return file.getUri().toString();
    }

    private static String saveToMediaStore(Context context, File temp, String fileName,
                                           String mimeType) throws IOException {
        boolean audio = mimeType != null && mimeType.startsWith("audio/");
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mimeType);
        values.put(MediaStore.MediaColumns.RELATIVE_PATH, audio
                ? Environment.DIRECTORY_MUSIC + "/Vidora"
                : Environment.DIRECTORY_MOVIES + "/Vidora");
        values.put(MediaStore.MediaColumns.IS_PENDING, 1);

        Uri collection = audio
                ? MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                : MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        Uri uri = context.getContentResolver().insert(collection, values);
        if (uri == null) throw new IOException("Could not create media entry");

        try (OutputStream out = context.getContentResolver().openOutputStream(uri);
             InputStream in = new java.io.FileInputStream(temp)) {
            if (out == null) throw new IOException("Could not open output stream");
            copy(in, out);
        } catch (IOException e) {
            try {
                context.getContentResolver().delete(uri, null, null);
            } catch (Exception ignored) {
            }
            throw e;
        }

        ContentValues done = new ContentValues();
        done.put(MediaStore.MediaColumns.IS_PENDING, 0);
        context.getContentResolver().update(uri, done, null, null);
        return uri.toString();
    }

    private static String saveToAppFolder(Context context, File temp, String fileName)
            throws IOException {
        File dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
        if (dir == null) dir = new File(context.getFilesDir(), "videos");
        File sub = new File(dir, "Vidora");
        if (!sub.exists() && !sub.mkdirs()) {
            sub = dir;
        }
        File target = uniqueFile(sub, fileName);
        try (InputStream in = new java.io.FileInputStream(temp);
             FileOutputStream out = new FileOutputStream(target)) {
            copy(in, out);
        }
        MediaScannerConnection.scanFile(context,
                new String[]{target.getAbsolutePath()}, null, null);
        return Uri.fromFile(target).toString();
    }

    private static File uniqueFile(File dir, String fileName) {
        File file = new File(dir, fileName);
        if (!file.exists()) return file;
        String base = fileName;
        String extension = "";
        int dot = fileName.lastIndexOf('.');
        if (dot > 0) {
            base = fileName.substring(0, dot);
            extension = fileName.substring(dot);
        }
        int index = 2;
        while (file.exists() && index < 999) {
            file = new File(dir, base + " (" + index + ")" + extension);
            index++;
        }
        return file;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        out.flush();
    }

    /**
     * Removes a saved download from wherever it was stored (SAF tree, MediaStore
     * or the app folder). Missing files are treated as success.
     */
    public static boolean delete(Context context, String uriString) {
        if (uriString == null || uriString.isEmpty()) return true;
        try {
            Uri uri = Uri.parse(uriString);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme();
            if ("content".equals(scheme)) {
                context.getContentResolver().delete(uri, null, null);
                return true;
            }
            if ("file".equals(scheme) && uri.getPath() != null) {
                File file = new File(uri.getPath());
                boolean deleted = !file.exists() || file.delete();
                MediaScannerConnection.scanFile(context,
                        new String[]{file.getAbsolutePath()}, null, null);
                return deleted;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static String mimeFor(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".mov")) return "video/quicktime";
        if (lower.endsWith(".ts")) return "video/mp2t";
        if (lower.endsWith(".m4a") || lower.endsWith(".m4b")) return "audio/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".aac")) return "audio/aac";
        if (lower.endsWith(".ogg") || lower.endsWith(".oga")) return "audio/ogg";
        if (lower.endsWith(".opus")) return "audio/opus";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".flac")) return "audio/flac";
        return "video/mp4";
    }
}
