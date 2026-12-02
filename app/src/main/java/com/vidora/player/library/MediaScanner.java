package com.vidora.player.library;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;

import com.vidora.player.data.AppDatabase;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class MediaScanner {

    public interface Callback {
        void onResult(List<LocalVideo> videos, List<LocalVideo> audio);
    }

    private MediaScanner() {
    }

    /**
     * Reads the device library on a background thread and posts the result to the
     * main thread. Videos and songs are split into two lists.
     */
    public static void scan(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        AppDatabase.io().execute(() -> {
            List<LocalVideo> videos = new ArrayList<>();
            List<LocalVideo> audio = new ArrayList<>();
            queryVideos(app, videos);
            queryAudio(app, audio);
            // New downloads are not in MediaStore yet, so add them from our folder.
            scanAppFolder(app, videos, audio);
            new Handler(Looper.getMainLooper()).post(() -> callback.onResult(videos, audio));
        });
    }

    @SuppressWarnings("deprecation")
    private static void queryVideos(Context context, List<LocalVideo> videos) {
        ContentResolver resolver = context.getContentResolver();
        // Android 10+ needs a volume URI to see internal and SD card media.
        Uri collection;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        } else {
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI;
        }

        String[] projection = {
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.SIZE,
                MediaStore.Video.Media.DATE_ADDED,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DATA,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT
        };

        try (Cursor cursor = resolver.query(collection, projection, null, null,
                MediaStore.Video.Media.DATE_ADDED + " DESC")) {
            if (cursor == null) return;
            // Cache column indexes once; looking them up inside the loop is slow.
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE);
            int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED);
            int bucketCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME);
            int dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA);
            int widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH);
            int heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                LocalVideo video = new LocalVideo();
                video.id = id;
                video.uri = Uri.withAppendedPath(collection, String.valueOf(id)).toString();
                video.name = cursor.getString(nameCol);
                video.duration = cursor.getLong(durCol);
                video.size = cursor.getLong(sizeCol);
                video.dateAdded = cursor.getLong(dateCol) * 1000L;
                // Bucket name is the folder shown in the Folders tab.
                video.folder = bucketCol >= 0 ? cursor.getString(bucketCol) : "Videos";
                video.path = dataCol >= 0 ? cursor.getString(dataCol) : "";
                video.width = widthCol >= 0 ? cursor.getInt(widthCol) : 0;
                video.height = heightCol >= 0 ? cursor.getInt(heightCol) : 0;
                if (video.folder == null || video.folder.trim().isEmpty()) {
                    video.folder = "Videos";
                }
                videos.add(video);
            }
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private static void queryAudio(Context context, List<LocalVideo> audio) {
        ContentResolver resolver = context.getContentResolver();
        // Same volume rule as videos, but for the Audio table.
        Uri collection;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
        } else {
            collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        }

        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DATA
        };

        try (Cursor cursor = resolver.query(collection, projection,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null,
                MediaStore.Audio.Media.DATE_ADDED + " DESC")) {
            if (cursor == null) return;
            // Only real music files are shown, not ringtones or notifications.
            int idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
            int nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
            int durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            int sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE);
            int dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED);
            int albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);

            while (cursor.moveToNext()) {
                long id = cursor.getLong(idCol);
                LocalVideo song = new LocalVideo();
                song.id = id;
                song.audio = true;
                song.uri = Uri.withAppendedPath(collection, String.valueOf(id)).toString();
                song.name = cursor.getString(nameCol);
                song.duration = cursor.getLong(durCol);
                song.size = cursor.getLong(sizeCol);
                song.dateAdded = cursor.getLong(dateCol) * 1000L;
                song.folder = albumCol >= 0 ? cursor.getString(albumCol) : "Music";
                // "<unknown>" is a placeholder tag; show a friendly default instead.
                if (song.folder == null || song.folder.trim().isEmpty()
                        || "<unknown>".equalsIgnoreCase(song.folder)) {
                    song.folder = "Music";
                }
                if (artistCol >= 0) {
                    String artist = cursor.getString(artistCol);
                    if (artist != null && !"<unknown>".equalsIgnoreCase(artist)) {
                        song.artist = artist;
                    }
                }
                song.path = dataCol >= 0 ? cursor.getString(dataCol) : "";
                audio.add(song);
            }
        } catch (Exception ignored) {
        }
    }

    private static void scanAppFolder(Context context, List<LocalVideo> videos,
                                      List<LocalVideo> audio) {
        // Downloads saved before the media scanner indexes them appear right away.
        try {
            File base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            if (base == null) return;
            List<File> files = new ArrayList<>();
            collectMedia(base, files, 0);
            if (files.isEmpty()) return;

            // Skip files MediaStore already returned, so nothing is listed twice.
            java.util.Set<String> known = new java.util.HashSet<>();
            for (LocalVideo video : videos) {
                if (video.path != null) known.add(video.path);
            }
            for (LocalVideo song : audio) {
                if (song.path != null) known.add(song.path);
            }

            for (File file : files) {
                if (known.contains(file.getAbsolutePath())) continue;
                LocalVideo media = new LocalVideo();
                media.id = -file.getAbsolutePath().hashCode();
                media.uri = Uri.fromFile(file).toString();
                media.name = file.getName();
                media.size = file.length();
                media.dateAdded = file.lastModified();
                media.folder = "Vidora";
                media.path = file.getAbsolutePath();
                readMetadata(media, file);
                if (media.audio) audio.add(media);
                else videos.add(media);
            }
        } catch (Exception ignored) {
        }
    }

    private static void collectMedia(File dir, List<File> out, int depth) {
        // Stop very deep recursion so a broken folder tree cannot hang the scan.
        if (dir == null || depth > 6) return;
        File[] children = dir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (child.isDirectory()) {
                collectMedia(child, out, depth + 1);
            } else {
                String name = child.getName().toLowerCase();
                if (name.endsWith(".mp4") || name.endsWith(".mkv") || name.endsWith(".webm")
                        || name.endsWith(".mov") || name.endsWith(".avi")
                        || name.endsWith(".m4v") || name.endsWith(".ts")
                        || name.endsWith(".mp3") || name.endsWith(".m4a")
                        || name.endsWith(".aac") || name.endsWith(".flac")
                        || name.endsWith(".wav") || name.endsWith(".ogg")
                        || name.endsWith(".opus")) {
                    out.add(child);
                }
            }
        }
    }

    private static void readMetadata(LocalVideo video, File file) {
        // Read duration/size/resolution directly, because MediaStore does not know this file yet.
        android.media.MediaMetadataRetriever retriever =
                new android.media.MediaMetadataRetriever();
        try {
            retriever.setDataSource(file.getAbsolutePath());
            String duration = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (duration != null) video.duration = Long.parseLong(duration);
            String width = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            String height = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            if (width != null) video.width = Integer.parseInt(width);
            if (height != null) video.height = Integer.parseInt(height);
            String hasVideo = retriever.extractMetadata(
                    android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
            if (!"yes".equalsIgnoreCase(hasVideo)) {
                video.audio = true;
            }
        } catch (Exception ignored) {
        } finally {
            try {
                retriever.release();
            } catch (Exception ignored) {
            }
        }
    }
}
