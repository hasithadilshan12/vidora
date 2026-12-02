package com.vidora.player.download;

import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.vidora.player.R;
import com.vidora.player.data.DownloadTask;
import com.vidora.player.player.PlayerActivity;
import com.vidora.player.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the download list into sections (Active, Completed, Failed) and draws
 * each row's progress, status text and action button.
 */
public class DownloadsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface Listener {
        void onOpen(DownloadTask task);

        void onDelete(DownloadTask task);

        void onDeleteFile(DownloadTask task);

        void onCancel(DownloadTask task);
    }

    private static final int TYPE_HEADER = 0;
    private static final int TYPE_TASK = 1;

    private static class Row {
        final String header;
        final DownloadTask task;

        Row(String header) {
            this.header = header;
            this.task = null;
        }

        Row(DownloadTask task) {
            this.header = null;
            this.task = task;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final Listener listener;

    public DownloadsAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<DownloadTask> tasks) {
        // Rebuild the section headers and their rows, then redraw once.
        rows.clear();
        List<DownloadTask> active = new ArrayList<>();
        List<DownloadTask> completed = new ArrayList<>();
        List<DownloadTask> failed = new ArrayList<>();
        for (DownloadTask task : tasks) {
            if (task.status == DownloadTask.STATUS_COMPLETED) completed.add(task);
            else if (task.status == DownloadTask.STATUS_FAILED) failed.add(task);
            else active.add(task);
        }
        if (!active.isEmpty()) {
            rows.add(new Row("Active"));
            for (DownloadTask task : active) rows.add(new Row(task));
        }
        if (!completed.isEmpty()) {
            rows.add(new Row("Completed"));
            for (DownloadTask task : completed) rows.add(new Row(task));
        }
        if (!failed.isEmpty()) {
            rows.add(new Row("Failed"));
            for (DownloadTask task : failed) rows.add(new Row(task));
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).header != null ? TYPE_HEADER : TYPE_TASK;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            return new HeaderHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_section_header, parent, false));
        }
        return new TaskHolder(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (holder instanceof HeaderHolder) {
            ((HeaderHolder) holder).text.setText(row.header);
            return;
        }
        DownloadTask task = row.task;
        TaskHolder taskHolder = (TaskHolder) holder;
        taskHolder.title.setText(task.title.isEmpty() ? "Video" : task.title);

        String status;
        // One readable line per state: percent/speed while downloading, size when done.
        switch (task.status) {
            case DownloadTask.STATUS_DOWNLOADING: {
                String percent = task.totalBytes > 0
                        ? (task.downloadedBytes * 100 / task.totalBytes) + "% · " : "";
                status = percent + FormatUtils.bytes(task.downloadedBytes)
                        + (task.totalBytes > 0 ? " of " + FormatUtils.bytes(task.totalBytes) : "")
                        + (task.speedBps > 0 ? " · " + FormatUtils.speed(task.speedBps) : "")
                        + (task.speedBps > 0 && task.totalBytes > 0
                        ? " · " + FormatUtils.eta(task.totalBytes - task.downloadedBytes,
                        task.speedBps) + " left" : "");
                break;
            }
            case DownloadTask.STATUS_PAUSED:
                status = "Paused · " + FormatUtils.bytes(task.downloadedBytes);
                break;
            case DownloadTask.STATUS_COMPLETED:
                status = FormatUtils.bytes(task.totalBytes) + " · Saved"
                        + (task.quality.isEmpty() ? "" : " · " + task.quality);
                break;
            case DownloadTask.STATUS_FAILED:
                status = "Failed" + (task.error.isEmpty() ? "" : " · " + task.error);
                break;
            default:
                status = task.error.isEmpty() ? "Queued" : "Queued · " + task.error;
                break;
        }
        taskHolder.status.setText(status);

        boolean showProgress = task.status == DownloadTask.STATUS_DOWNLOADING
                || task.status == DownloadTask.STATUS_PAUSED;
        taskHolder.progress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
        if (showProgress) {
            if (task.totalBytes > 0) {
                taskHolder.progress.setIndeterminate(false);
                taskHolder.progress.setProgressCompat(
                        (int) (task.downloadedBytes * 100 / task.totalBytes), true);
            } else {
                taskHolder.progress.setIndeterminate(true);
            }
        }

        int actionIcon;
        switch (task.status) {
            case DownloadTask.STATUS_DOWNLOADING:
                actionIcon = R.drawable.ic_pause;
                break;
            case DownloadTask.STATUS_PAUSED:
                actionIcon = R.drawable.ic_play;
                break;
            case DownloadTask.STATUS_COMPLETED:
                actionIcon = R.drawable.ic_play_circle;
                break;
            case DownloadTask.STATUS_FAILED:
                actionIcon = R.drawable.ic_refresh;
                break;
            default:
                actionIcon = R.drawable.ic_close;
                break;
        }
        taskHolder.action.setImageResource(actionIcon);

        taskHolder.action.setOnClickListener(v -> {
            switch (task.status) {
                case DownloadTask.STATUS_DOWNLOADING:
                    DownloadService.pause(requireContext(taskHolder), task.id);
                    break;
                case DownloadTask.STATUS_PAUSED:
                    DownloadService.resume(requireContext(taskHolder), task.id);
                    break;
                case DownloadTask.STATUS_QUEUED:
                    listener.onCancel(task);
                    break;
                case DownloadTask.STATUS_COMPLETED:
                    listener.onOpen(task);
                    break;
                default:
                    DownloadService.retry(requireContext(taskHolder), task.id);
                    break;
            }
        });

        taskHolder.itemView.setOnClickListener(v -> {
            if (task.status == DownloadTask.STATUS_COMPLETED) {
                listener.onOpen(task);
            }
        });

        taskHolder.itemView.setOnLongClickListener(v -> {
            showActions(v, task);
            return true;
        });
    }

    private android.content.Context requireContext(RecyclerView.ViewHolder holder) {
        return holder.itemView.getContext();
    }

    private void showActions(View anchor, DownloadTask task) {
        // Long-press menu. Downloading rows only offer cancel/remove.
        android.content.Context context = anchor.getContext();
        List<String> options = new ArrayList<>();
        List<Integer> actions = new ArrayList<>();
        if (task.status == DownloadTask.STATUS_COMPLETED) {
            options.add("Play");
            actions.add(1);
        }
        if (task.status != DownloadTask.STATUS_COMPLETED) {
            options.add("Cancel download");
            actions.add(2);
        }
        if (task.status == DownloadTask.STATUS_COMPLETED) {
            options.add("Delete from device");
            actions.add(4);
        }
        options.add("Remove from list");
        actions.add(3);

        new MaterialAlertDialogBuilder(context)
                .setTitle(task.title)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    int action = actions.get(which);
                    if (action == 1) listener.onOpen(task);
                    else if (action == 2) listener.onCancel(task);
                    else if (action == 4) listener.onDeleteFile(task);
                    else listener.onDelete(task);
                })
                .show();
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static class HeaderHolder extends RecyclerView.ViewHolder {
        final TextView text;

        HeaderHolder(@NonNull View itemView) {
            super(itemView);
            text = itemView.findViewById(R.id.txt_section);
        }
    }

    static class TaskHolder extends RecyclerView.ViewHolder {
        final TextView title;
        final TextView status;
        final LinearProgressIndicator progress;
        final ImageButton action;
        final ImageView icon;

        TaskHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.txt_title);
            status = itemView.findViewById(R.id.txt_status);
            progress = itemView.findViewById(R.id.progress);
            action = itemView.findViewById(R.id.btn_action);
            icon = itemView.findViewById(R.id.img_icon);
        }
    }
}
