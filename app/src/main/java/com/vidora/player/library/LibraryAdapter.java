package com.vidora.player.library;

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.MaterialColors;
import com.vidora.player.R;
import com.vidora.player.util.FormatUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shows videos or songs in a grid or a list.
 *
 * It also handles "selection mode": long press one item, then tap more items
 * to pick several files and delete them together.
 */
public class LibraryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final int MODE_GRID = 0;
    public static final int MODE_LIST = 1;

    public interface Listener {
        // Normal tap: play the video or the song.
        void onVideoClick(LocalVideo video);

        // "More" button (kept for the old bottom sheet flow).
        void onVideoMore(LocalVideo video, View anchor);

        // Selection count changed, so the screen can update its top bar.
        void onSelectionChanged();
    }

    private final List<LocalVideo> items = new ArrayList<>();
    private final Set<String> favorites = new HashSet<>();
    private final Set<String> selected = new HashSet<>();
    private final Listener listener;

    private int mode = MODE_GRID;
    private boolean audioMode;
    private boolean selectionMode;

    // A long press may also fire a normal click when the row is rebound for the
    // selection badge. This timestamp blocks that unwanted play/select toggle.
    private long suppressClickUntil;

    public LibraryAdapter(Listener listener) {
        this.listener = listener;
    }

    // ------------------------------------------------------------ selection

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public int getSelectedCount() {
        return selected.size();
    }

    public Set<String> getSelectedUris() {
        return new HashSet<>(selected);
    }

    /** Returns the selected items in the same order as the list. */
    public List<LocalVideo> getSelectedItems() {
        List<LocalVideo> result = new ArrayList<>();
        for (LocalVideo video : items) {
            if (selected.contains(video.uri)) result.add(video);
        }
        return result;
    }

    public void setSelectionMode(boolean enabled) {
        if (selectionMode == enabled) return;
        selectionMode = enabled;
        if (!enabled) selected.clear();
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    public void toggleSelection(LocalVideo video) {
        if (selected.contains(video.uri)) {
            selected.remove(video.uri);
        } else {
            selected.add(video.uri);
        }
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    public void selectAll() {
        selected.clear();
        for (LocalVideo video : items) {
            selected.add(video.uri);
        }
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    public void clearSelection() {
        selected.clear();
        notifyDataSetChanged();
        listener.onSelectionChanged();
    }

    // ------------------------------------------------------------ list data

    public void setAudioMode(boolean audioMode) {
        if (this.audioMode != audioMode) {
            this.audioMode = audioMode;
            notifyDataSetChanged();
        }
    }

    public void submit(List<LocalVideo> videos) {
        items.clear();
        if (videos != null) items.addAll(videos);
        notifyDataSetChanged();
    }

    public void setFavorites(Set<String> uris) {
        favorites.clear();
        if (uris != null) favorites.addAll(uris);
        notifyDataSetChanged();
    }

    public void setMode(int mode) {
        if (this.mode != mode) {
            this.mode = mode;
            notifyDataSetChanged();
        }
    }

    @Override
    public int getItemViewType(int position) {
        return mode;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        Context context = parent.getContext();
        if (viewType == MODE_LIST) {
            View view = LayoutInflater.from(context).inflate(R.layout.item_video_list, parent, false);
            return new VideoHolder(view);
        }
        View view = LayoutInflater.from(context).inflate(R.layout.item_video_grid, parent, false);
        return new VideoHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        LocalVideo video = items.get(position);
        VideoHolder vh = (VideoHolder) holder;

        // Title and the small details line under it.
        vh.title.setText(video.title());
        vh.duration.setText(FormatUtils.time(video.duration));

        String meta;
        if (video.audio) {
            meta = video.artist == null || video.artist.isEmpty()
                    ? FormatUtils.bytes(video.size)
                    : video.artist + " \u00B7 " + FormatUtils.bytes(video.size);
            vh.meta.setText(meta);
        } else if (mode == MODE_GRID) {
            meta = video.qualityLabel().isEmpty()
                    ? FormatUtils.bytes(video.size)
                    : video.qualityLabel() + " \u00B7 " + FormatUtils.bytes(video.size);
            vh.meta.setText(meta);
        } else {
            String quality = video.qualityLabel();
            meta = FormatUtils.bytes(video.size)
                    + (quality.isEmpty() ? "" : " \u00B7 " + quality)
                    + " \u00B7 " + FormatUtils.ago(video.dateAdded);
            vh.meta.setText(meta);
        }

        // Small heart for favorites.
        boolean isFav = favorites.contains(video.uri);
        if (vh.fav != null) {
            vh.fav.setVisibility(isFav ? View.VISIBLE : View.GONE);
        }

        // Audio files get the purple note tile, videos get a real thumbnail.
        if (video.audio || audioMode) {
            Glide.with(vh.thumb.getContext()).clear(vh.thumb);
            vh.thumb.setBackgroundResource(R.drawable.bg_audio_gradient);
            vh.thumb.setScaleType(ImageView.ScaleType.CENTER);
            vh.thumb.setImageResource(R.drawable.ic_music_art);
            int pad = Math.round(30 * vh.thumb.getResources().getDisplayMetrics().density);
            vh.thumb.setPadding(0, 0, 0, pad);
        } else {
            vh.thumb.setBackgroundResource(R.drawable.bg_thumb_placeholder);
            vh.thumb.setPadding(0, 0, 0, 0);
            RequestOptions options = new RequestOptions()
                    .frame(1_000_000L)
                    .centerCrop()
                    .placeholder(R.drawable.bg_thumb_placeholder)
                    .error(R.drawable.bg_thumb_placeholder);

            Glide.with(vh.thumb.getContext())
                    .load(Uri.parse(video.uri))
                    .apply(options)
                    .into(vh.thumb);
        }

        // Selection look: check badge plus a purple border on the card.
        boolean isSelected = selectionMode && selected.contains(video.uri);
        if (vh.check != null) {
            vh.check.setVisibility(isSelected ? View.VISIBLE : View.GONE);
        }
        if (vh.itemView instanceof MaterialCardView) {
            MaterialCardView card = (MaterialCardView) vh.itemView;
            int stroke = isSelected
                    ? Math.round(2 * vh.itemView.getResources().getDisplayMetrics().density) : 0;
            card.setStrokeWidth(stroke);
            card.setStrokeColor(MaterialColors.getColor(card,
                    com.google.android.material.R.attr.colorPrimary));
        }

        // Tap = play normally, or select/unselect while picking files.
        vh.itemView.setOnClickListener(v -> {
            if (System.currentTimeMillis() < suppressClickUntil) return;
            if (selectionMode) {
                toggleSelection(video);
            } else {
                listener.onVideoClick(video);
            }
        });

        // Long press starts selection mode with this item already picked.
        vh.itemView.setOnLongClickListener(v -> {
            // Ignore the click that often follows this long press.
            suppressClickUntil = System.currentTimeMillis() + 600;
            if (!selectionMode) {
                setSelectionMode(true);
                toggleSelection(video);
            } else {
                toggleSelection(video);
            }
            return true;
        });

        if (vh.more != null) {
            vh.more.setOnClickListener(v -> listener.onVideoMore(video, v));
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VideoHolder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final TextView title;
        final TextView meta;
        final TextView duration;
        final ImageView fav;
        final ImageView check;
        final View more;

        VideoHolder(@NonNull View itemView) {
            super(itemView);
            thumb = itemView.findViewById(R.id.img_thumb);
            title = itemView.findViewById(R.id.txt_title);
            meta = itemView.findViewById(R.id.txt_meta);
            duration = itemView.findViewById(R.id.txt_duration);
            fav = itemView.findViewById(R.id.img_fav);
            check = itemView.findViewById(R.id.img_check);
            more = null;
        }
    }
}
