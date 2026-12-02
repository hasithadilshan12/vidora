package com.vidora.player.download;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.FragmentActivity;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vidora.player.R;
import com.vidora.player.browser.VideoDetector;
import com.vidora.player.data.DownloadTask;
import com.vidora.player.data.Prefs;
import com.vidora.player.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * "Download" dialog. Fills a URL (or the clipboard), guesses a file name,
 * detects HLS/DASH, asks which HLS quality to use and adds a DownloadTask.
 */
public final class DownloadDialog {

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    private DownloadDialog() {
    }

    public static void show(Activity activity, String url) {
        show(activity, url, null, null);
    }

    public static void show(Activity activity, String url, String title, String type) {
        if (!(activity instanceof FragmentActivity) || activity.isFinishing()) return;

        String initialUrl = url;
        // No link given: offer whatever is on the clipboard.
        if (initialUrl == null || initialUrl.trim().isEmpty()) {
            try {
                ClipboardManager clipboard = (ClipboardManager) activity
                        .getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null && clipboard.hasPrimaryClip()) {
                    ClipData clip = clipboard.getPrimaryClip();
                    if (clip != null && clip.getItemCount() > 0) {
                        CharSequence text = clip.getItemAt(0).coerceToText(activity);
                        initialUrl = text == null ? "" : text.toString().trim();
                    }
                }
            } catch (Exception ignored) {
            }
        }

        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_download, null);
        EditText urlInput = view.findViewById(R.id.edit_url);
        EditText nameInput = view.findViewById(R.id.edit_name);
        TextView typeText = view.findViewById(R.id.txt_type);
        LinearLayout qualityContainer = view.findViewById(R.id.quality_container);
        Spinner qualitySpinner = view.findViewById(R.id.spinner_quality);
        ProgressBar analyzeProgress = view.findViewById(R.id.progress_analyze);

        urlInput.setText(initialUrl == null ? "" : initialUrl);

        String resolvedType = type != null ? type : VideoDetector.typeFor(url == null ? "" : url);
        String guessedTitle = title;
        if (guessedTitle == null) {
            guessedTitle = guessName(initialUrl);
        }
        nameInput.setText(FormatUtils.sanitizeFileName(guessedTitle));
        typeText.setText(labelFor(resolvedType));

        final String[] selectedQuality = {""};
        final List<HlsParser.Variant>[] variants = new List[]{new ArrayList<>()};

        Runnable analyze = () -> {
            // Only HLS playlists need a quality list; other links stay as they are.
            String value = urlInput.getText().toString().trim();
            if (value.isEmpty()) return;
            String kind = VideoDetector.typeFor(value);
            typeText.setText(labelFor(kind));
            if (!"hls".equals(kind)) {
                qualityContainer.setVisibility(View.GONE);
                return;
            }
            analyzeProgress.setVisibility(View.VISIBLE);
            // Read the master playlist on a background thread, then update the spinner.
            new Thread(() -> {
                try (Response response = CLIENT.newCall(new Request.Builder()
                        .url(value).build()).execute()) {
                    if (!response.isSuccessful() || response.body() == null) return;
                    String text = response.body().string();
                    HlsParser.Playlist playlist = HlsParser.parse(text, value);
                    if (!playlist.master || playlist.variants.isEmpty()) return;
                    List<HlsParser.Variant> list = new ArrayList<>(playlist.variants);
                    list.sort((a, b) -> Integer.compare(b.height, a.height));
                    new Handler(Looper.getMainLooper()).post(() -> {
                        variants[0] = list;
                        List<String> labels = new ArrayList<>();
                        labels.add("Auto (best quality)");
                        for (HlsParser.Variant variant : list) {
                            String label = variant.label();
                            if (variant.bandwidth > 0) {
                                label += " · " + Math.round(variant.bandwidth / 1000.0) + " kbps";
                            }
                            labels.add(label);
                        }
                        ArrayAdapter<String> adapter = new ArrayAdapter<>(activity,
                                android.R.layout.simple_spinner_item, labels);
                        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                        qualitySpinner.setAdapter(adapter);
                        qualitySpinner.setSelection(0);
                        qualityContainer.setVisibility(View.VISIBLE);
                        analyzeProgress.setVisibility(View.GONE);
                    });
                } catch (Exception e) {
                    new Handler(Looper.getMainLooper()).post(() ->
                            analyzeProgress.setVisibility(View.GONE));
                }
            }).start();
        };

        urlInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) analyze.run();
        });

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle("Download video")
                .setView(view)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_download, null);

        androidx.appcompat.app.AlertDialog dialog = builder.create();
        // The positive button is replaced so the dialog stays open while we validate.
        dialog.setOnShowListener(d -> dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    String value = urlInput.getText().toString().trim();
                    if (value.isEmpty()) {
                        urlInput.setError("Enter a video URL");
                        return;
                    }
                    if (DownloadGuard.isBlockedUrl(value)) {
                        urlInput.setError(DownloadGuard.message());
                        return;
                    }
                    String kind = VideoDetector.typeFor(value);
                    DownloadTask task = new DownloadTask();
                    task.url = value;
                    task.title = nameInput.getText().toString().trim();
                    if (task.title.isEmpty()) task.title = guessName(value);
                    task.fileName = FormatUtils.sanitizeFileName(task.title);
                    task.type = kind;
                    task.status = DownloadTask.STATUS_QUEUED;
                    task.createdAt = System.currentTimeMillis();
                    task.updatedAt = task.createdAt;
                    task.totalBytes = 0;
                    int selection = qualitySpinner.getSelectedItemPosition();
                    if (qualityContainer.getVisibility() == View.VISIBLE
                            && selection > 0 && selection <= variants[0].size()) {
                        HlsParser.Variant variant = variants[0].get(selection - 1);
                        task.quality = variant.height > 0
                                ? variant.height + "p" : variant.label();
                    }
                    task.mimeType = DownloadStorage.mimeFor(task.fileName);
                    DownloadService.enqueue(activity, task);
                    Toast.makeText(activity,
                            "Added to downloads" + (Prefs.isWifiOnly()
                                    ? " (Wi-Fi only)" : ""), Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                }));
        dialog.show();
        analyze.run();
    }

    private static String guessName(String url) {
        if (url == null || url.isEmpty()) return "Video";
        try {
            String path = Uri.parse(url).getLastPathSegment();
            if (path == null) return "Video";
            int dot = path.lastIndexOf('.');
            if (dot > 0) path = path.substring(0, dot);
            return path.isEmpty() ? "Video" : Uri.decode(path);
        } catch (Exception e) {
            return "Video";
        }
    }

    private static String labelFor(String type) {
        switch (type) {
            case "hls":
                return "HLS stream (.m3u8)";
            case "dash":
                return "DASH stream (.mpd)";
            default:
                return "Direct video file";
        }
    }
}
