package com.vidora.player.library;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Favorite;
import com.vidora.player.music.MusicController;
import com.vidora.player.player.PlayerActivity;
import com.vidora.player.util.FormatUtils;

/**
 * Bottom sheet opened for a single video or song. It shows a preview and the
 * actions: play, favorite, share, file details and delete.
 */
public class VideoActionsSheet extends BottomSheetDialogFragment {

    // The item is passed as plain arguments so the sheet survives rotation.
    private static final String ARG_URI = "uri";
    private static final String ARG_TITLE = "title";
    private static final String ARG_FOLDER = "folder";
    private static final String ARG_DURATION = "duration";
    private static final String ARG_SIZE = "size";
    private static final String ARG_PATH = "path";
    private static final String ARG_WIDTH = "width";
    private static final String ARG_HEIGHT = "height";
    private static final String ARG_DATE = "date";
    private static final String ARG_AUDIO = "audio";

    public static VideoActionsSheet newInstance(LocalVideo video) {
        VideoActionsSheet sheet = new VideoActionsSheet();
        Bundle args = new Bundle();
        args.putString(ARG_URI, video.uri);
        args.putString(ARG_TITLE, video.title());
        args.putString(ARG_FOLDER, video.folder);
        args.putLong(ARG_DURATION, video.duration);
        args.putLong(ARG_SIZE, video.size);
        args.putString(ARG_PATH, video.path);
        args.putInt(ARG_WIDTH, video.width);
        args.putInt(ARG_HEIGHT, video.height);
        args.putLong(ARG_DATE, video.dateAdded);
        args.putBoolean(ARG_AUDIO, video.audio);
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.bottom_sheet_video_actions, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Bundle args = requireArguments();
        String uri = args.getString(ARG_URI, "");
        String title = args.getString(ARG_TITLE, "Video");

        ImageView thumb = view.findViewById(R.id.img_thumb);
        TextView txtTitle = view.findViewById(R.id.txt_title);
        TextView txtMeta = view.findViewById(R.id.txt_meta);

        txtTitle.setText(title);
        txtMeta.setText(FormatUtils.bytes(args.getLong(ARG_SIZE))
                + " · " + FormatUtils.time(args.getLong(ARG_DURATION)));

        if (args.getBoolean(ARG_AUDIO, false)) {
            // Songs have no video frame, so show the purple music tile.
            Glide.with(this).clear(thumb);
            thumb.setBackgroundResource(R.drawable.bg_audio_gradient);
            thumb.setScaleType(ImageView.ScaleType.CENTER);
            thumb.setImageResource(R.drawable.ic_music_art);
        } else {
            Glide.with(this)
                    .load(Uri.parse(uri))
                    .apply(new RequestOptions().frame(1_000_000L).centerCrop()
                            .placeholder(R.drawable.bg_thumb_placeholder)
                            .error(R.drawable.bg_thumb_placeholder))
                    .into(thumb);
        }

        view.findViewById(R.id.row_play).setOnClickListener(v -> {
            if (args.getBoolean(ARG_AUDIO, false)) {
                // Songs open in the background music queue, not the video player.
                LocalVideo song = new LocalVideo();
                song.uri = uri;
                song.name = title;
                song.audio = true;
                MusicController.get(requireContext())
                        .playQueue(java.util.Collections.singletonList(song), 0);
                dismiss();
                return;
            }
            Intent intent = new Intent(requireContext(), PlayerActivity.class);
            intent.putExtra(PlayerActivity.EXTRA_URI, uri);
            intent.putExtra(PlayerActivity.EXTRA_TITLE, title);
            intent.putExtra(PlayerActivity.EXTRA_FOLDER, args.getString(ARG_FOLDER, ""));
            intent.putExtra(PlayerActivity.EXTRA_AUDIO, args.getBoolean(ARG_AUDIO, false));
            startActivity(intent);
            dismiss();
        });

        TextView favoriteRow = view.findViewById(R.id.row_favorite);
        updateFavoriteLabel(favoriteRow, uri);

        favoriteRow.setOnClickListener(v -> AppDatabase.run(() -> {
            // Toggle on the database thread, then update the row on the UI thread.
            Favorite existing = AppDatabase.get().favorites().find(uri);
            if (existing == null) {
                AppDatabase.get().favorites().insert(new Favorite(uri, title, args.getLong(ARG_DURATION)));
            } else {
                AppDatabase.get().favorites().delete(uri);
            }
            if (isAdded()) {
                requireActivity().runOnUiThread(() -> {
                    updateFavoriteLabel(favoriteRow, uri);
                    Toast.makeText(requireContext(),
                            existing == null ? "Added to favorites" : "Removed from favorites",
                            Toast.LENGTH_SHORT).show();
                });
            }
        }));

        view.findViewById(R.id.row_share).setOnClickListener(v -> {
            boolean isAudio = args.getBoolean(ARG_AUDIO, false);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType(isAudio ? "audio/*" : "video/*");
            share.putExtra(Intent.EXTRA_STREAM, Uri.parse(uri));
            // Give the chosen app read access to this one file.
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, isAudio ? "Share song" : "Share video"));
            dismiss();
        });

        view.findViewById(R.id.row_info).setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), FileInfoActivity.class);
            intent.putExtras(args);
            startActivity(intent);
            dismiss();
        });

        view.findViewById(R.id.row_delete).setOnClickListener(v -> {
            // The detail screen owns the delete confirmation and system prompt.
            Intent intent = new Intent(requireContext(), FileInfoActivity.class);
            intent.putExtras(args);
            intent.putExtra(FileInfoActivity.EXTRA_PROMPT_DELETE, true);
            startActivity(intent);
            dismiss();
        });
    }

    private void updateFavoriteLabel(TextView row, String uri) {
        // Read the saved favorite state in the background.
        AppDatabase.run(() -> {
            Favorite favorite = AppDatabase.get().favorites().find(uri);
            if (!isAdded()) return;
            requireActivity().runOnUiThread(() -> {
                row.setText(favorite == null ? "Favorite" : "Remove from favorites");
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(
                        favorite == null ? R.drawable.ic_favorite_border : R.drawable.ic_favorite, 0, 0, 0);
            });
        });
    }
}
