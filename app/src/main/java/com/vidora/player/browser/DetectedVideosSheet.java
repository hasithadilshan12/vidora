package com.vidora.player.browser;

import android.app.Activity;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.vidora.player.R;
import com.vidora.player.download.DownloadDialog;

import java.util.ArrayList;
import java.util.List;

public class DetectedVideosSheet extends BottomSheetDialogFragment {

    private static final String ARG_VIDEOS = "videos";

    public static DetectedVideosSheet newInstance(ArrayList<DetectedVideo> videos) {
        DetectedVideosSheet sheet = new DetectedVideosSheet();
        Bundle args = new Bundle();
        args.putSerializable(ARG_VIDEOS, videos);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_detected, container, false);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        List<DetectedVideo> videos = new ArrayList<>();
        if (getArguments() != null) {
            Object data = getArguments().getSerializable(ARG_VIDEOS);
            if (data instanceof List) videos = (List<DetectedVideo>) data;
        }

        TextView subtitle = view.findViewById(R.id.txt_subtitle);
        subtitle.setText(videos.size() + (videos.size() == 1 ? " video found" : " videos found"));

        RecyclerView recycler = view.findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        DetectedAdapter adapter = new DetectedAdapter(videos, video -> {
            Activity activity = getActivity();
            if (activity != null) {
                DownloadDialog.show(activity, video.url, video.title, video.type);
                dismiss();
            }
        });
        recycler.setAdapter(adapter);
    }

    interface OnDownload {
        void onDownload(DetectedVideo video);
    }

    static class DetectedAdapter extends RecyclerView.Adapter<DetectedAdapter.Holder> {

        private final List<DetectedVideo> items;
        private final OnDownload listener;

        DetectedAdapter(List<DetectedVideo> items, OnDownload listener) {
            this.items = items;
            this.listener = listener;
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_detected, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            DetectedVideo video = items.get(position);
            holder.title.setText(video.title == null || video.title.isEmpty()
                    ? "Video " + (position + 1) : video.title);
            holder.meta.setText(video.meta());
            holder.download.setOnClickListener(v -> listener.onDownload(video));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static class Holder extends RecyclerView.ViewHolder {
            final TextView title;
            final TextView meta;
            final View download;

            Holder(@NonNull View itemView) {
                super(itemView);
                title = itemView.findViewById(R.id.txt_title);
                meta = itemView.findViewById(R.id.txt_meta);
                download = itemView.findViewById(R.id.btn_download);
            }
        }
    }
}
