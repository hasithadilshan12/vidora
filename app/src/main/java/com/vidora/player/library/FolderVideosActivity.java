package com.vidora.player.library;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.vidora.player.R;
import com.vidora.player.data.Prefs;
import com.vidora.player.music.MusicController;
import com.vidora.player.player.PlayerActivity;
import com.vidora.player.util.PermissionUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;

/**
 * Shows every video (and song) inside one folder.
 * Supports multi-select: long press one file, tap more, then delete together.
 */
public class FolderVideosActivity extends AppCompatActivity implements LibraryAdapter.Listener {

    public static final String EXTRA_FOLDER = "folder";

    private LibraryAdapter adapter;
    private RecyclerView recycler;
    private View emptyState;
    private MaterialToolbar toolbar;
    private final List<LocalVideo> videos = new ArrayList<>();
    private final List<String> pendingDelete = new ArrayList<>();
    private String folder;
    private int sortMode;

    // Result of the Android 11+ system delete dialog.
    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK) {
                            finishDelete(new ArrayList<>(pendingDelete), 0);
                        } else {
                            pendingDelete.clear();
                        }
                    });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_folder_videos);
        com.vidora.player.util.InsetsUtils.applySystemBars(findViewById(R.id.root));
        folder = getIntent().getStringExtra(EXTRA_FOLDER);
        if (folder == null) folder = "Videos";

        toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(folder);
        toolbar.setNavigationOnClickListener(v -> {
            if (adapter != null && adapter.isSelectionMode()) {
                exitSelection();
            } else {
                finish();
            }
        });

        sortMode = Prefs.getFolderSortMode();
        showNormalMenu();
        toolbar.setOnMenuItemClickListener(item -> {
            // Normal mode: only the sort button is here.
            if (adapter == null || !adapter.isSelectionMode()) {
                if (item.getItemId() == R.id.action_sort) {
                    View anchor = toolbar.findViewById(R.id.action_sort);
                    showSortMenu(anchor != null ? anchor : toolbar);
                    return true;
                }
                return false;
            }
            // Selection mode: more / select all / delete.
            if (item.getItemId() == R.id.action_more) {
                List<LocalVideo> picked = adapter.getSelectedItems();
                if (picked.size() == 1) {
                    VideoActionsSheet.newInstance(picked.get(0))
                            .show(getSupportFragmentManager(), "actions");
                }
                return true;
            }
            if (item.getItemId() == R.id.action_select_all) {
                if (adapter.getSelectedCount() == adapter.getItemCount()) {
                    exitSelection();
                } else {
                    adapter.selectAll();
                }
                return true;
            }
            if (item.getItemId() == R.id.action_delete) {
                confirmDelete();
                return true;
            }
            return false;
        });

        recycler = findViewById(R.id.recycler);
        emptyState = findViewById(R.id.empty_state);
        TextView emptyTitle = emptyState.findViewById(R.id.empty_title);
        emptyTitle.setText("Folder is empty");

        adapter = new LibraryAdapter(this);
        adapter.setMode(LibraryAdapter.MODE_LIST);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.setAdapter(adapter);

        // Back closes selection mode first, then leaves the screen.
        selectionBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                exitSelection();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, selectionBack);

        if (PermissionUtils.hasVideoPermission(this)) {
            load();
        }
    }

    private void load() {
        MediaScanner.scan(this, (list, audio) -> {
            videos.clear();
            for (LocalVideo video : list) {
                if (folder.equals(video.folder)) videos.add(video);
            }
            sortVideos();
            adapter.submit(videos);
            recycler.setVisibility(videos.isEmpty() ? View.GONE : View.VISIBLE);
            emptyState.setVisibility(videos.isEmpty() ? View.VISIBLE : View.GONE);
            toolbar.setSubtitle(videos.size() + (videos.size() == 1 ? " video" : " videos"));
        });
    }

    // ------------------------------------------------------------ selection

    private void showNormalMenu() {
        toolbar.getMenu().clear();
        toolbar.inflateMenu(R.menu.folder_videos);
        toolbar.setTitle(folder);
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        toolbar.setSubtitle(videos.size() + (videos.size() == 1 ? " video" : " videos"));
    }

    private void enterSelection() {
        toolbar.getMenu().clear();
        toolbar.inflateMenu(R.menu.selection);
        toolbar.setNavigationIcon(R.drawable.ic_close);
        toolbar.setSubtitle(null);
    }

    private void exitSelection() {
        if (adapter != null) adapter.setSelectionMode(false);
    }

    /** Called by the adapter whenever the number of picked files changes. */
    @Override
    public void onSelectionChanged() {
        boolean active = adapter.isSelectionMode();
        if (!active) {
            showNormalMenu();
            setBackEnabled(false);
            return;
        }
        enterSelection();
        int count = adapter.getSelectedCount();
        toolbar.setTitle(count == 1 ? "1 selected" : count + " selected");
        // "More" only works with one file, because it opens the single item sheet.
        android.view.MenuItem more = toolbar.getMenu().findItem(R.id.action_more);
        if (more != null) {
            more.setEnabled(count == 1);
        }
        setBackEnabled(true);
    }

    private void setBackEnabled(boolean enabled) {
        if (selectionBack != null) selectionBack.setEnabled(enabled);
    }

    private OnBackPressedCallback selectionBack;

    /** Confirms before deleting the picked files from the device. */
    private void confirmDelete() {
        final List<LocalVideo> items = adapter.getSelectedItems();
        if (items.isEmpty()) return;
        String title;
        String message;
        if (items.size() == 1) {
            title = "Delete file?";
            message = "\"" + items.get(0).title()
                    + "\" will be permanently deleted from this device.";
        } else {
            title = "Delete " + items.size() + " files?";
            message = items.size() + " files will be permanently deleted from this device.";
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_delete, (dialog, which) -> deleteItems(items))
                .show();
    }

    private void deleteItems(List<LocalVideo> items) {
        List<Uri> uris = new ArrayList<>();
        pendingDelete.clear();
        for (LocalVideo video : items) {
            uris.add(Uri.parse(video.uri));
            pendingDelete.add(video.uri);
        }

        if (MediaDeleteHelper.requestSystemDelete(this, uris, deleteLauncher)) {
            return;
        }
        MediaDeleteHelper.Result result = MediaDeleteHelper.deleteDirectly(this, uris);
        finishDelete(new ArrayList<>(pendingDelete), result.failed);
    }

    private void finishDelete(List<String> uris, int failed) {
        pendingDelete.clear();
        if (uris.isEmpty()) return;

        MediaDeleteHelper.cleanDatabase(uris);
        MusicController.get(this).dropDeletedSongs(new HashSet<>(uris));

        int deleted = uris.size() - Math.max(0, failed);
        exitSelection();
        load();

        if (deleted > 0) {
            Toast.makeText(this, deleted == 1 ? "File deleted" : deleted + " files deleted",
                    Toast.LENGTH_SHORT).show();
        }
        if (failed > 0) {
            Toast.makeText(this,
                    failed + " file" + (failed == 1 ? "" : "s") + " could not be deleted",
                    Toast.LENGTH_SHORT).show();
        }
    }

    // ------------------------------------------------------------ playback

    @Override
    public void onVideoClick(LocalVideo video) {
        if (video.audio) {
            List<LocalVideo> queue = new ArrayList<>();
            int index = 0;
            for (LocalVideo item : videos) {
                if (!item.audio) continue;
                if (item.uri.equals(video.uri)) index = queue.size();
                queue.add(item);
            }
            if (queue.isEmpty()) queue.add(video);
            MusicController.get(this).playQueue(queue, index);
            return;
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URI, video.uri);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, video.title());
        intent.putExtra(PlayerActivity.EXTRA_FOLDER, video.folder);
        intent.putExtra(PlayerActivity.EXTRA_AUDIO, video.audio);
        startActivity(intent);
    }

    @Override
    public void onVideoMore(LocalVideo video, View anchor) {
        VideoActionsSheet.newInstance(video).show(getSupportFragmentManager(), "actions");
    }

    // ------------------------------------------------------------ sort menu

    private void showSortMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] labels = {
                "Date added (newest)",
                "Date added (oldest)",
                "Name (A–Z)",
                "Name (Z–A)",
                "File size",
                "Duration"
        };
        for (int i = 0; i < labels.length; i++) {
            menu.getMenu().add(0, i, i, labels[i]);
        }
        menu.setOnMenuItemClickListener(item -> {
            sortMode = item.getItemId();
            Prefs.setFolderSortMode(sortMode);
            sortVideos();
            adapter.submit(videos);
            return true;
        });
        menu.show();
    }

    private void sortVideos() {
        Comparator<LocalVideo> comparator;
        switch (sortMode) {
            case 1:
                comparator = (a, b) -> Long.compare(a.dateAdded, b.dateAdded);
                break;
            case 2:
                comparator = (a, b) -> a.title().compareToIgnoreCase(b.title());
                break;
            case 3:
                comparator = (a, b) -> b.title().compareToIgnoreCase(a.title());
                break;
            case 4:
                comparator = (a, b) -> Long.compare(b.size, a.size);
                break;
            case 5:
                comparator = (a, b) -> Long.compare(b.duration, a.duration);
                break;
            default:
                comparator = (a, b) -> Long.compare(b.dateAdded, a.dateAdded);
        }
        videos.sort(comparator);
    }
}
