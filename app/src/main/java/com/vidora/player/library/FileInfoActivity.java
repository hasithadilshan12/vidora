package com.vidora.player.library;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.RecoverableSecurityException;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.IntentSender;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.music.MusicController;
import com.vidora.player.player.PlayerActivity;
import com.vidora.player.util.FormatUtils;

import java.util.Collections;

public class FileInfoActivity extends AppCompatActivity {

    public static final String EXTRA_PROMPT_DELETE = "prompt_delete";

    private String uriString;
    private String title;
    private String folder;
    private long size;
    private long duration;
    private int width;
    private int height;
    private long date;
    private String path;
    private boolean audio;

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK) {
                            afterDelete();
                        }
                    });

    private String pendingRename;
    private boolean renameRetried;
    private final ActivityResultLauncher<IntentSenderRequest> writeLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK && pendingRename != null) {
                            String name = pendingRename;
                            pendingRename = null;
                            rename(name);
                        } else {
                            pendingRename = null;
                        }
                    });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_file_info);
        com.vidora.player.util.InsetsUtils.applySystemBars(findViewById(R.id.root));

        Intent intent = getIntent();
        uriString = intent.getStringExtra("uri");
        title = intent.getStringExtra("title");
        folder = intent.getStringExtra("folder");
        size = intent.getLongExtra("size", 0);
        duration = intent.getLongExtra("duration", 0);
        width = intent.getIntExtra("width", 0);
        height = intent.getIntExtra("height", 0);
        date = intent.getLongExtra("date", 0);
        path = intent.getStringExtra("path");
        audio = intent.getBooleanExtra("audio", false);

        if (uriString == null) {
            finish();
            return;
        }
        if (title == null) title = "Video";
        if (folder == null) folder = "";

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        ImageView thumb = findViewById(R.id.img_thumb);
        Glide.with(this)
                .load(Uri.parse(uriString))
                .apply(new RequestOptions().frame(2_000_000L).centerCrop()
                        .placeholder(R.drawable.bg_thumb_placeholder)
                        .error(R.drawable.bg_thumb_placeholder))
                .into(thumb);

        TextView txtTitle = findViewById(R.id.txt_title);
        TextView txtSubtitle = findViewById(R.id.txt_subtitle);
        txtTitle.setText(title);
        txtSubtitle.setText(FormatUtils.bytes(size) + " · " + FormatUtils.time(duration));

        LinearLayout container = findViewById(R.id.info_container);
        addRow(container, "Folder", folder);
        addRow(container, "Size", FormatUtils.bytes(size));
        addRow(container, "Duration", FormatUtils.time(duration));
        if (width > 0 && height > 0) {
            addRow(container, "Resolution", width + " × " + height);
        }
        if (date > 0) addRow(container, "Added", FormatUtils.dateTime(date));
        if (path != null && !path.isEmpty()) addRow(container, "Path", path);

        findViewById(R.id.btn_play_overlay).setOnClickListener(v -> openPlayer());
        findViewById(R.id.btn_open).setOnClickListener(v -> openPlayer());
        findViewById(R.id.btn_share).setOnClickListener(v -> share());
        findViewById(R.id.btn_rename).setOnClickListener(v -> showRenameDialog());
        findViewById(R.id.btn_delete).setOnClickListener(v -> confirmDelete());

        if (intent.getBooleanExtra(EXTRA_PROMPT_DELETE, false)) {
            confirmDelete();
        }
    }

    private void addRow(LinearLayout container, String label, String value) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_info_row, container, false);
        TextView labelView = row.findViewById(R.id.txt_label);
        TextView valueView = row.findViewById(R.id.txt_value);
        labelView.setText(label);
        valueView.setText(value == null || value.isEmpty() ? "—" : value);
        container.addView(row);
    }

    private void openPlayer() {
        if (audio) {
            LocalVideo song = new LocalVideo();
            song.uri = uriString;
            song.name = title;
            song.audio = true;
            MusicController.get(this).playQueue(Collections.singletonList(song), 0);
            return;
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URI, uriString);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, title);
        intent.putExtra(PlayerActivity.EXTRA_FOLDER, folder);
        startActivity(intent);
    }

    private void share() {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("video/*");
        share.putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString));
        share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(share, "Share video"));
    }

    private void showRenameDialog() {
        renameRetried = false;
        EditText input = new EditText(this);
        input.setText(title);
        input.setSelectAllOnFocus(true);
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding / 2, padding, padding / 2);

        new MaterialAlertDialogBuilder(this)
                .setTitle("Rename video")
                .setView(input)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String newName = input.getText().toString().trim();
                    if (!newName.isEmpty()) rename(newName);
                })
                .show();
    }

    private void rename(String newName) {
        try {
            String fileName = newName;
            String current = uriString.contains("/") ? uriString : "";
            String extension = ".mp4";
            int dot = title.lastIndexOf('.');
            if (dot > 0) extension = title.substring(dot);
            if (!fileName.toLowerCase().endsWith(extension.toLowerCase())) {
                fileName = fileName + extension;
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            Uri uri = Uri.parse(uriString);
            int updated = getContentResolver().update(uri, values, null, null);
            if (updated > 0) {
                renameRetried = false;
                title = FormatUtils.stripExtension(fileName);
                TextView txtTitle = findViewById(R.id.txt_title);
                txtTitle.setText(title);
                Toast.makeText(this, "Renamed", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Could not rename this file", Toast.LENGTH_SHORT).show();
            }
        } catch (SecurityException e) {
            // Android 11+ requires a one-time user grant before we may rename media
            // that was created by another app (downloads, camera, other galleries).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !renameRetried) {
                try {
                    pendingRename = newName;
                    renameRetried = true;
                    PendingIntent request = MediaStore.createWriteRequest(
                            getContentResolver(), Collections.singletonList(Uri.parse(uriString)));
                    writeLauncher.launch(new IntentSenderRequest.Builder(
                            request.getIntentSender()).build());
                    return;
                } catch (Exception ignored) {
                    pendingRename = null;
                }
            }
            // Android 10 asks the user to confirm renaming media owned by other apps.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    && e instanceof RecoverableSecurityException && !renameRetried) {
                pendingRename = newName;
                renameRetried = true;
                try {
                    IntentSender sender = ((RecoverableSecurityException) e)
                            .getUserAction().getActionIntent().getIntentSender();
                    writeLauncher.launch(new IntentSenderRequest.Builder(sender).build());
                    return;
                } catch (Exception ignored) {
                }
            }
            Toast.makeText(this, "Rename not permitted for this file", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Rename failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete video?")
                .setMessage("\"" + title + "\" will be permanently deleted from this device.")
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete, (dialog, which) -> delete())
                .show();
    }

    private void delete() {
        Uri uri = Uri.parse(uriString);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                PendingIntent pendingIntent = MediaStore.createDeleteRequest(
                        getContentResolver(), Collections.singletonList(uri));
                deleteLauncher.launch(new IntentSenderRequest.Builder(
                        pendingIntent.getIntentSender()).build());
            } else {
                int rows = getContentResolver().delete(uri, null, null);
                if (rows > 0) {
                    afterDelete();
                } else {
                    Toast.makeText(this, "Could not delete this file", Toast.LENGTH_SHORT).show();
                }
            }
        } catch (SecurityException e) {
            // Android 10 asks the user to confirm deleting media owned by other apps.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                    && e instanceof RecoverableSecurityException) {
                try {
                    IntentSender sender = ((RecoverableSecurityException) e)
                            .getUserAction().getActionIntent().getIntentSender();
                    deleteLauncher.launch(new IntentSenderRequest.Builder(sender).build());
                    return;
                } catch (Exception ignored) {
                }
            }
            Toast.makeText(this, "Delete failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Delete failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void afterDelete() {
        String deletedUri = uriString;
        AppDatabase.run(() -> {
            AppDatabase.get().favorites().delete(deletedUri);
            AppDatabase.get().history().delete(deletedUri);
        });
        Toast.makeText(this, "Video deleted", Toast.LENGTH_SHORT).show();
        finish();
    }
}
