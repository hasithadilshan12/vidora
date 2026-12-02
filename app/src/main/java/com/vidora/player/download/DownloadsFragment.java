package com.vidora.player.download;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.DownloadTask;
import com.vidora.player.library.LocalVideo;
import com.vidora.player.music.MusicController;
import com.vidora.player.player.PlayerActivity;

import java.util.List;

/**
 * Downloads tab. Watches the Room download table and lists active, completed and
 * failed downloads. Tapping a finished row opens it in the app.
 */
public class DownloadsFragment extends Fragment implements DownloadsAdapter.Listener {

    private DownloadsAdapter adapter;
    private RecyclerView recycler;
    private View emptyState;
    private TextView subtitle;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_downloads, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        recycler = view.findViewById(R.id.recycler);
        emptyState = view.findViewById(R.id.empty_state);
        subtitle = view.findViewById(R.id.txt_subtitle);

        adapter = new DownloadsAdapter(this);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(adapter);

        TextView emptyTitle = emptyState.findViewById(R.id.empty_title);
        TextView emptyMessage = emptyState.findViewById(R.id.empty_message);
        emptyTitle.setText(R.string.downloads_empty_title);
        emptyMessage.setText(R.string.downloads_empty_message);

        ExtendedFloatingActionButton fab = view.findViewById(R.id.fab_add);
        fab.setOnClickListener(v -> DownloadDialog.show(requireActivity(), null));

        AppDatabase.get().downloads().observeAll().observe(getViewLifecycleOwner(), tasks -> {
            // Room pushes changes, so progress rows update without refreshing by hand.
            adapter.submit(tasks);
            updateEmpty(tasks);
            updateSubtitle(tasks);
        });

        // Continue anything that was queued before the app was closed.
        DownloadService.startQueue(requireContext());
    }

    private void updateEmpty(List<DownloadTask> tasks) {
        boolean empty = tasks == null || tasks.isEmpty();
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        recycler.setVisibility(empty ? View.GONE : View.VISIBLE);
    }

    private void updateSubtitle(List<DownloadTask> tasks) {
        if (tasks == null) {
            subtitle.setText("0 downloads");
            return;
        }
        int active = 0;
        int completed = 0;
        for (DownloadTask task : tasks) {
            if (task.status == DownloadTask.STATUS_COMPLETED) completed++;
            else active++;
        }
        subtitle.setText(active + " active · " + completed + " completed");
    }

    @Override
    public void onOpen(DownloadTask task) {
        if (task.filePath == null || task.filePath.isEmpty()) return;
        // Audio goes to the music queue, everything else to the video player.
        if (task.mimeType != null && task.mimeType.startsWith("audio/")) {
            LocalVideo song = new LocalVideo();
            song.uri = task.filePath;
            song.name = task.title == null || task.title.isEmpty() ? "Audio" : task.title;
            song.audio = true;
            MusicController.get(requireContext())
                    .playQueue(java.util.Collections.singletonList(song), 0);
            return;
        }
        Intent intent = new Intent(requireContext(), PlayerActivity.class);
        intent.putExtra(PlayerActivity.EXTRA_URI, task.filePath);
        intent.putExtra(PlayerActivity.EXTRA_TITLE,
                task.title == null || task.title.isEmpty() ? "Video" : task.title);
        startActivity(intent);
    }

    @Override
    public void onDelete(DownloadTask task) {
        if (task.status != DownloadTask.STATUS_COMPLETED) {
            DownloadService.cancel(requireContext(), task.id);
        }
        AppDatabase.run(() -> AppDatabase.get().downloads().delete(task.id));
    }

    @Override
    public void onDeleteFile(DownloadTask task) {
        // Delete the file on the disk, then forget the row.
        final android.content.Context context = requireContext().getApplicationContext();
        AppDatabase.run(() -> {
            DownloadStorage.delete(context, task.filePath);
            AppDatabase.get().downloads().delete(task.id);
        });
    }

    @Override
    public void onCancel(DownloadTask task) {
        DownloadService.cancel(requireContext(), task.id);
    }
}
