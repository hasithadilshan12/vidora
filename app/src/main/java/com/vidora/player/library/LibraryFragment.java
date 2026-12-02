package com.vidora.player.library;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Favorite;
import com.vidora.player.data.Prefs;
import com.vidora.player.music.MusicController;
import com.vidora.player.player.PlayerActivity;
import com.vidora.player.util.FormatUtils;
import com.vidora.player.util.PermissionUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class LibraryFragment extends Fragment implements LibraryAdapter.Listener,
        FolderAdapter.Listener {

    private RecyclerView recycler;
    private LibraryAdapter videoAdapter;
    private FolderAdapter folderAdapter;
    private TextView subtitle;
    private EditText search;
    private TabLayout tabs;
    private ImageButton btnView;
    private ImageButton btnSort;
    private View emptyState;
    private TextView emptyTitle;
    private TextView emptyMessage;
    private MaterialButton emptyAction;

    // Views for multi-select mode.
    private View browseHeader;
    private View selectionBar;
    private TextView txtSelected;
    private ImageButton btnSelectedActions;
    private ImageButton btnSelectAll;
    private ImageButton btnSelectDelete;
    private OnBackPressedCallback selectionBack;
    private final List<String> pendingDelete = new ArrayList<>();

    private final List<LocalVideo> allVideos = new ArrayList<>();
    private final List<LocalVideo> allAudio = new ArrayList<>();
    private final List<LocalVideo> visible = new ArrayList<>();
    private final Set<String> favoriteUris = new HashSet<>();
    private int tab = 0;
    private boolean listMode;
    private boolean permissionAsked;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    granted -> {
                        permissionAsked = true;
                        if (PermissionUtils.hasVideoPermission(requireContext())) {
                            loadVideos();
                        } else {
                            showPermissionState();
                        }
                    });

    private final ActivityResultLauncher<String> musicNotificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                    });

    // Result of the Android 11+ "delete these files?" system dialog.
    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK) {
                            finishDelete(new ArrayList<>(pendingDelete), 0);
                        } else {
                            pendingDelete.clear();
                        }
                    });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_library, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recycler = view.findViewById(R.id.recycler);
        subtitle = view.findViewById(R.id.txt_subtitle);
        search = view.findViewById(R.id.edit_search);
        tabs = view.findViewById(R.id.tab_layout);
        btnView = view.findViewById(R.id.btn_view);
        btnSort = view.findViewById(R.id.btn_sort);
        emptyState = view.findViewById(R.id.empty_state);
        emptyTitle = view.findViewById(R.id.empty_title);
        emptyMessage = view.findViewById(R.id.empty_message);
        emptyAction = view.findViewById(R.id.empty_action);

        browseHeader = view.findViewById(R.id.browse_header);
        selectionBar = view.findViewById(R.id.selection_bar);
        txtSelected = view.findViewById(R.id.txt_selected);
        btnSelectedActions = view.findViewById(R.id.btn_selected_actions);
        btnSelectAll = view.findViewById(R.id.btn_select_all);
        btnSelectDelete = view.findViewById(R.id.btn_select_delete);

        view.findViewById(R.id.btn_select_close).setOnClickListener(v ->
                videoAdapter.setSelectionMode(false));
        btnSelectedActions.setOnClickListener(v -> {
            List<LocalVideo> picked = videoAdapter.getSelectedItems();
            if (picked.size() == 1) {
                VideoActionsSheet.newInstance(picked.get(0))
                        .show(getChildFragmentManager(), "video_actions");
            }
        });
        btnSelectAll.setOnClickListener(v -> {
            int total = videoAdapter.getItemCount();
            if (total > 0 && videoAdapter.getSelectedCount() == total) {
                videoAdapter.setSelectionMode(false);
            } else {
                videoAdapter.selectAll();
            }
        });
        btnSelectDelete.setOnClickListener(v -> confirmDeleteSelected());

        // Back button leaves selection mode first, then works as usual.
        selectionBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                videoAdapter.setSelectionMode(false);
            }
        };
        requireActivity().getOnBackPressedDispatcher()
                .addCallback(getViewLifecycleOwner(), selectionBack);

        listMode = Prefs.isLibraryListMode();
        tab = Math.max(0, Math.min(3, Prefs.getLastTab()));

        videoAdapter = new LibraryAdapter(this);
        folderAdapter = new FolderAdapter(this);
        recycler.setAdapter(videoAdapter);
        applyLayoutManager();
        updateViewIcon();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                render();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tabItem) {
                tab = tabItem.getPosition();
                Prefs.setLastTab(tab);
                applyLayoutManager();
                render();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tabItem) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tabItem) {
            }
        });

        if (tabs.getTabAt(tab) != null) {
            tabs.getTabAt(tab).select();
        }

        btnView.setOnClickListener(v -> {
            listMode = !listMode;
            Prefs.setLibraryListMode(listMode);
            applyLayoutManager();
            updateViewIcon();
        });

        btnSort.setOnClickListener(this::showSortMenu);

        emptyAction.setOnClickListener(v -> requestPermission());

        AppDatabase.get().favorites().observeAll().observe(getViewLifecycleOwner(), favorites -> {
            favoriteUris.clear();
            if (favorites != null) {
                for (Favorite favorite : favorites) {
                    favoriteUris.add(favorite.uri);
                }
            }
            videoAdapter.setFavorites(favoriteUris);
            if (tab == 3) render();
        });

        if (PermissionUtils.hasVideoPermission(requireContext())) {
            loadVideos();
        } else {
            showPermissionState();
            requestPermission();
        }
    }

    private void requestPermission() {
        java.util.LinkedHashSet<String> permissions = new java.util.LinkedHashSet<>();
        permissions.add(PermissionUtils.videoPermission());
        if (Build.VERSION.SDK_INT >= 33) {
            permissions.add(PermissionUtils.audioPermission());
        }
        permissionLauncher.launch(permissions.toArray(new String[0]));
    }

    private void updateViewIcon() {
        btnView.setImageResource(listMode ? R.drawable.ic_list : R.drawable.ic_grid);
        btnView.setContentDescription(getString(listMode ? R.string.library_grid : R.string.library_list));
    }

    private void applyLayoutManager() {
        if (tab == 2) {
            folderAdapter.setMode(listMode ? FolderAdapter.MODE_LIST : FolderAdapter.MODE_GRID);
            if (listMode) {
                recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
            } else {
                recycler.setLayoutManager(new GridLayoutManager(requireContext(), 2));
            }
            recycler.setAdapter(folderAdapter);
        } else {
            if (listMode) {
                recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
            } else {
                recycler.setLayoutManager(new GridLayoutManager(requireContext(), 2));
            }
            videoAdapter.setMode(listMode ? LibraryAdapter.MODE_LIST : LibraryAdapter.MODE_GRID);
            videoAdapter.setAudioMode(tab == 1);
            recycler.setAdapter(videoAdapter);
        }
    }

    private void loadVideos() {
        MediaScanner.scan(requireContext(), (videos, audio) -> {
            if (!isAdded()) return;
            allVideos.clear();
            allVideos.addAll(videos);
            allAudio.clear();
            allAudio.addAll(audio);
            render();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (PermissionUtils.hasVideoPermission(requireContext())) {
            loadVideos();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        // Leaving this tab always closes selection mode.
        if (hidden && videoAdapter != null) {
            videoAdapter.setSelectionMode(false);
        }
        if (!hidden && isAdded() && PermissionUtils.hasVideoPermission(requireContext())) {
            loadVideos();
        }
    }

    private void render() {
        if (recycler == null) return;

        String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        List<LocalVideo> filtered = new ArrayList<>();
        if (tab == 3) {
            for (LocalVideo video : allVideos) {
                if (favoriteUris.contains(video.uri)) filtered.add(video);
            }
            for (LocalVideo song : allAudio) {
                if (favoriteUris.contains(song.uri)) filtered.add(song);
            }
            if (!query.isEmpty()) {
                List<LocalVideo> matches = new ArrayList<>();
                for (LocalVideo item : filtered) {
                    if (item.title().toLowerCase(Locale.getDefault()).contains(query)
                            || (item.artist != null
                            && item.artist.toLowerCase(Locale.getDefault()).contains(query))) {
                        matches.add(item);
                    }
                }
                filtered = matches;
            }
        } else {
            List<LocalVideo> source = tab == 1 ? allAudio : allVideos;
            for (LocalVideo video : source) {
                if (query.isEmpty()
                        || video.title().toLowerCase(Locale.getDefault()).contains(query)
                        || (video.artist != null
                        && video.artist.toLowerCase(Locale.getDefault()).contains(query))) {
                    filtered.add(video);
                }
            }
        }

        sort(filtered);
        visible.clear();
        visible.addAll(filtered);

        long videoSize = 0;
        for (LocalVideo video : allVideos) videoSize += video.size;
        long audioSize = 0;
        for (LocalVideo song : allAudio) audioSize += song.size;

        if (tab == 3) {
            subtitle.setText(filtered.size() + (filtered.size() == 1 ? " favorite" : " favorites"));
        } else if (tab == 1) {
            subtitle.setText(allAudio.size()
                    + (allAudio.size() == 1 ? " song · " : " songs · ")
                    + FormatUtils.bytes(audioSize));
        } else {
            subtitle.setText(allVideos.size() + " videos · " + FormatUtils.bytes(videoSize));
        }

        boolean hasItems = !filtered.isEmpty();
        if (tab == 2) {
            folderAdapter.submit(buildFolders(filtered));
            emptyState.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            recycler.setVisibility(hasItems ? View.VISIBLE : View.GONE);
            emptyTitle.setText(R.string.library_empty_title);
            emptyMessage.setText(R.string.library_empty_message);
            emptyAction.setVisibility(View.GONE);
        } else {
            videoAdapter.submit(filtered);
            emptyState.setVisibility(hasItems ? View.GONE : View.VISIBLE);
            recycler.setVisibility(hasItems ? View.VISIBLE : View.GONE);
            if (tab == 3) {
                emptyTitle.setText("No favorites yet");
                emptyMessage.setText("Long-press a video or song and tap Favorite to save it here.");
                emptyAction.setVisibility(View.GONE);
            } else if (tab == 1) {
                if (!PermissionUtils.hasAudioPermission(requireContext())) {
                    emptyTitle.setText("Allow music access");
                    emptyMessage.setText("Vidora needs access to audio files to list your music.");
                    emptyAction.setVisibility(View.VISIBLE);
                    emptyAction.setText(R.string.permission_grant);
                    emptyAction.setOnClickListener(v -> requestPermission());
                } else {
                    emptyTitle.setText("No music yet");
                    emptyMessage.setText("Audio files on this device will appear here.");
                    emptyAction.setVisibility(View.GONE);
                }
            } else {
                emptyTitle.setText(R.string.library_empty_title);
                emptyMessage.setText(R.string.library_empty_message);
                emptyAction.setVisibility(View.GONE);
            }
        }
    }

    private void sort(List<LocalVideo> list) {
        Comparator<LocalVideo> comparator;
        switch (Prefs.getSortMode()) {
            case 1:
                comparator = (a, b) -> a.title().compareToIgnoreCase(b.title());
                break;
            case 2:
                comparator = (a, b) -> Long.compare(b.size, a.size);
                break;
            case 3:
                comparator = (a, b) -> Long.compare(b.duration, a.duration);
                break;
            default:
                comparator = (a, b) -> Long.compare(b.dateAdded, a.dateAdded);
        }
        list.sort(comparator);
    }

    private List<FolderAdapter.FolderGroup> buildFolders(List<LocalVideo> videos) {
        Map<String, FolderAdapter.FolderGroup> map = new HashMap<>();
        for (LocalVideo video : videos) {
            FolderAdapter.FolderGroup group = map.get(video.folder);
            if (group == null) {
                group = new FolderAdapter.FolderGroup(video.folder);
                map.put(video.folder, group);
            }
            group.videos.add(video);
        }
        List<FolderAdapter.FolderGroup> groups = new ArrayList<>(map.values());
        groups.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        return groups;
    }

    private void showSortMenu(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, "Date added");
        menu.getMenu().add(0, 2, 1, "Name");
        menu.getMenu().add(0, 3, 2, "File size");
        menu.getMenu().add(0, 4, 3, "Duration");
        menu.setOnMenuItemClickListener(item -> {
            Prefs.setSortMode(item.getItemId() - 1);
            render();
            return true;
        });
        menu.show();
    }

    private void showPermissionState() {
        if (getView() == null) return;
        recycler.setVisibility(View.GONE);
        emptyState.setVisibility(View.VISIBLE);
        emptyTitle.setText("Allow video access");
        emptyMessage.setText(R.string.permission_video_message);
        emptyAction.setVisibility(View.VISIBLE);
        emptyAction.setText(R.string.permission_grant);
        emptyAction.setOnClickListener(v -> requestPermission());
    }

    @Override
    public void onVideoClick(LocalVideo video) {
        if (video.audio) {
            playMusic(video);
            return;
        }
        MusicController.get(requireContext()).pauseIfPlaying();
        Intent intent = new Intent(requireContext(), PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URI, video.uri);
        intent.putExtra(PlayerActivity.EXTRA_TITLE, video.title());
        intent.putExtra(PlayerActivity.EXTRA_FOLDER, video.folder);
        intent.putExtra(PlayerActivity.EXTRA_AUDIO, false);
        startActivity(intent);
    }

    /**
     * Starts the tapped song with the whole visible music list as the queue, so
     * Next / Previous and the notification work like a normal music player.
     */
    private void playMusic(LocalVideo song) {
        List<LocalVideo> queue = new ArrayList<>();
        for (LocalVideo item : visible) {
            if (item.audio) queue.add(item);
        }
        int index = 0;
        for (int i = 0; i < queue.size(); i++) {
            if (queue.get(i).uri.equals(song.uri)) {
                index = i;
                break;
            }
        }
        if (queue.isEmpty()) {
            queue.add(song);
            index = 0;
        }
        MusicController.get(requireContext()).playQueue(queue, index);
        if (Build.VERSION.SDK_INT >= 33
                && !PermissionUtils.hasNotificationPermission(requireContext())) {
            musicNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    @Override
    public void onVideoMore(LocalVideo video, View anchor) {
        VideoActionsSheet sheet = VideoActionsSheet.newInstance(video);
        sheet.show(getChildFragmentManager(), "video_actions");
    }

    @Override
    public void onSelectionChanged() {
        updateSelectionUi();
    }

    /** Shows the selection bar and hides the normal search / tab header. */
    private void updateSelectionUi() {
        if (selectionBar == null) return;
        boolean active = videoAdapter.isSelectionMode();
        int count = videoAdapter.getSelectedCount();

        browseHeader.setVisibility(active ? View.GONE : View.VISIBLE);
        search.setVisibility(active ? View.GONE : View.VISIBLE);
        tabs.setVisibility(active ? View.GONE : View.VISIBLE);
        selectionBar.setVisibility(active ? View.VISIBLE : View.GONE);
        if (selectionBack != null) selectionBack.setEnabled(active);
        if (!active) return;

        txtSelected.setText(count == 1 ? "1 selected" : count + " selected");

        // Single-item actions only make sense with exactly one file picked.
        btnSelectedActions.setEnabled(count == 1);
        btnSelectedActions.setAlpha(count == 1 ? 1f : 0.35f);

        boolean hasItems = videoAdapter.getItemCount() > 0;
        btnSelectAll.setEnabled(hasItems);
        btnSelectAll.setAlpha(hasItems ? 1f : 0.35f);

        boolean canDelete = count > 0;
        btnSelectDelete.setEnabled(canDelete);
        btnSelectDelete.setAlpha(canDelete ? 1f : 0.35f);
    }

    /** Asks first, because deleting from the device cannot be undone. */
    private void confirmDeleteSelected() {
        final List<LocalVideo> items = videoAdapter.getSelectedItems();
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
        new MaterialAlertDialogBuilder(requireContext())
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

        // Android 11+: one system dialog for the whole list.
        if (MediaDeleteHelper.requestSystemDelete(requireContext(), uris, deleteLauncher)) {
            return;
        }

        // Android 7-10: delete directly and count the results.
        MediaDeleteHelper.Result result = MediaDeleteHelper.deleteDirectly(requireContext(), uris);
        finishDelete(new ArrayList<>(pendingDelete), result.failed);
    }

    /** Cleans the database, refreshes the lists and reports the result. */
    private void finishDelete(List<String> uris, int failed) {
        pendingDelete.clear();
        if (uris.isEmpty()) return;

        MediaDeleteHelper.cleanDatabase(uris);
        MusicController.get(requireContext()).dropDeletedSongs(new HashSet<>(uris));

        int deleted = uris.size() - Math.max(0, failed);
        videoAdapter.setSelectionMode(false);
        loadVideos();

        if (deleted > 0) {
            Toast.makeText(requireContext(),
                    deleted == 1 ? "File deleted" : deleted + " files deleted",
                    Toast.LENGTH_SHORT).show();
        }
        if (failed > 0) {
            Toast.makeText(requireContext(),
                    failed + " file" + (failed == 1 ? "" : "s") + " could not be deleted",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onFolderClick(FolderAdapter.FolderGroup group) {
        Intent intent = new Intent(requireContext(), FolderVideosActivity.class);
        intent.putExtra(FolderVideosActivity.EXTRA_FOLDER, group.name);
        startActivity(intent);
    }
}
