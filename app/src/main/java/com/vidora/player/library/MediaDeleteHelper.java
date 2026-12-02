package com.vidora.player.library;

import android.app.PendingIntent;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;

import com.vidora.player.data.AppDatabase;

import java.util.List;

/**
 * Small helper for deleting one file or many files at once.
 *
 * Android 11 and newer show a single system dialog for the whole list.
 * Older versions delete the files directly (the app already has permission).
 */
public final class MediaDeleteHelper {

    private MediaDeleteHelper() {
    }

    /** Result of a direct delete: how many files were removed and how many failed. */
    public static final class Result {
        public final int deleted;
        public final int failed;

        Result(int deleted, int failed) {
            this.deleted = deleted;
            this.failed = failed;
        }
    }

    /**
     * Asks the system to delete every URI with one confirmation dialog.
     *
     * @return true when the dialog was opened, false when this Android version
     * does not support it (or the request failed).
     */
    public static boolean requestSystemDelete(Context context, List<Uri> uris,
                                              ActivityResultLauncher<IntentSenderRequest> launcher) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false;
        try {
            PendingIntent intent = MediaStore.createDeleteRequest(
                    context.getContentResolver(), uris);
            launcher.launch(new IntentSenderRequest.Builder(intent.getIntentSender()).build());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Deletes the files one by one. Used on Android 7-10 and as a fallback. */
    public static Result deleteDirectly(Context context, List<Uri> uris) {
        int deleted = 0;
        int failed = 0;
        for (Uri uri : uris) {
            try {
                int rows = context.getContentResolver().delete(uri, null, null);
                if (rows > 0) deleted++;
                else failed++;
            } catch (Exception e) {
                failed++;
            }
        }
        return new Result(deleted, failed);
    }

    /** Removes favorites and playback history rows for files that are gone. */
    public static void cleanDatabase(List<String> uris) {
        AppDatabase.run(() -> {
            for (String uri : uris) {
                AppDatabase.get().favorites().delete(uri);
                AppDatabase.get().history().delete(uri);
            }
        });
    }
}
