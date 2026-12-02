package com.vidora.player.library;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.vidora.player.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Shows the Folders tab: one card per MediaStore bucket, with the number of
 * videos inside. Tapping a card opens that folder.
 */
public class FolderAdapter extends RecyclerView.Adapter<FolderAdapter.Holder> {

    public static final int MODE_LIST = 0;
    public static final int MODE_GRID = 1;

    public static class FolderGroup {
        public final String name;
        public final List<LocalVideo> videos = new ArrayList<>();

        public FolderGroup(String name) {
            this.name = name;
        }
    }

    public interface Listener {
        void onFolderClick(FolderGroup group);
    }

    // Full groups are kept so the click listener can pass videos to the folder screen.
    private final List<FolderGroup> items = new ArrayList<>();
    private final Listener listener;
    private int mode = MODE_LIST;

    public FolderAdapter(Listener listener) {
        this.listener = listener;
    }

    public void setMode(int mode) {
        if (this.mode != mode) {
            this.mode = mode;
            notifyDataSetChanged();
        }
    }

    public void submit(List<FolderGroup> groups) {
        items.clear();
        if (groups != null) items.addAll(groups);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(viewType == MODE_GRID ? R.layout.item_folder_grid : R.layout.item_folder,
                        parent, false);
        return new Holder(view);
    }

    @Override
    public int getItemViewType(int position) {
        return mode;
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        FolderGroup group = items.get(position);
        holder.name.setText(group.name);
        int count = group.videos.size();
        holder.count.setText(count + (count == 1 ? " video" : " videos"));
        holder.itemView.setOnClickListener(v -> listener.onFolderClick(group));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView count;

        Holder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.txt_folder);
            count = itemView.findViewById(R.id.txt_count);
        }
    }
}
