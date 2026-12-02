package com.vidora.player.music;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.Player;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.common.util.concurrent.ListenableFuture;
import com.vidora.player.R;
import com.vidora.player.library.LocalVideo;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * One shared connection to {@link MusicService} for the whole app. The service
 * owns playback, so songs survive screen changes, backgrounding and PiP-free
 * navigation through the library.
 */
public final class MusicController {

    public interface Listener {
        void onMusicChanged();
    }

    private static MusicController instance;

    private final Context context;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private final List<Runnable> pending = new ArrayList<>();

    private MediaController controller;
    private boolean connecting;
    private Uri artworkUri;

    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onEvents(@NonNull Player player, @NonNull Player.Events events) {
            notifyListeners();
        }
    };

    private MusicController(Context context) {
        this.context = context;
    }

    public static synchronized MusicController get(Context context) {
        if (instance == null) {
            instance = new MusicController(context.getApplicationContext());
        }
        return instance;
    }

    // ---------------------------------------------------------------- listeners

    public void addListener(@NonNull Listener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
        connect();
        listener.onMusicChanged();
    }

    public void removeListener(@NonNull Listener listener) {
        listeners.remove(listener);
    }

    private void notifyListeners() {
        for (Listener listener : listeners) {
            try {
                listener.onMusicChanged();
            } catch (Exception ignored) {
            }
        }
    }

    // ---------------------------------------------------------------- connection

    private void connect() {
        if (controller != null || connecting) return;
        connecting = true;
        SessionToken token = new SessionToken(context,
                new ComponentName(context, MusicService.class));
        ListenableFuture<MediaController> future =
                new MediaController.Builder(context, token).buildAsync();
        future.addListener(() -> {
            connecting = false;
            try {
                controller = future.get();
                controller.addListener(playerListener);
                notifyListeners();
            } catch (Exception e) {
                controller = null;
            }
            List<Runnable> actions = new ArrayList<>(pending);
            pending.clear();
            if (controller != null) {
                for (Runnable action : actions) {
                    try {
                        action.run();
                    } catch (Exception ignored) {
                    }
                }
            }
        }, ContextCompat.getMainExecutor(context));
    }

    private void whenReady(Runnable action) {
        if (controller != null) {
            action.run();
        } else {
            pending.add(action);
            connect();
        }
    }

    // ---------------------------------------------------------------- playback

    public void playQueue(List<LocalVideo> songs, int startIndex) {
        if (songs == null || songs.isEmpty()) return;
        Uri art = artworkUri();
        List<MediaItem> items = new ArrayList<>(songs.size());
        for (LocalVideo song : songs) {
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                    .setTitle(song.title())
                    .setArtist(song.artist == null || song.artist.trim().isEmpty()
                            ? "Unknown artist" : song.artist)
                    .setIsBrowsable(false)
                    .setIsPlayable(true);
            if (art != null) metadata.setArtworkUri(art);
            items.add(new MediaItem.Builder()
                    .setUri(song.uri)
                    .setMediaMetadata(metadata.build())
                    .build());
        }
        int index = Math.max(0, Math.min(startIndex, items.size() - 1));
        whenReady(() -> {
            controller.setMediaItems(items, index, 0);
            controller.setRepeatMode(Player.REPEAT_MODE_ALL);
            controller.prepare();
            controller.play();
        });
    }

    public void toggle() {
        if (controller == null) {
            connect();
            return;
        }
        if (controller.isPlaying()) {
            controller.pause();
        } else {
            if (controller.getPlaybackState() == Player.STATE_IDLE
                    || controller.getPlaybackState() == Player.STATE_ENDED) {
                controller.prepare();
            }
            controller.play();
        }
    }

    public void next() {
        if (controller != null) controller.seekToNext();
    }

    public void previous() {
        if (controller != null) controller.seekToPrevious();
    }

    public void seekTo(long positionMs) {
        if (controller != null) controller.seekTo(Math.max(0, positionMs));
    }

    public void pauseIfPlaying() {
        if (controller != null && controller.isPlaying()) controller.pause();
    }

    /**
     * Files were deleted while a queue is open. If any song in the queue is
     * gone, stop and clear it so the player does not jump to a broken file.
     */
    public void dropDeletedSongs(Set<String> deletedUris) {
        if (controller == null || deletedUris == null || deletedUris.isEmpty()) return;
        for (int i = 0; i < controller.getMediaItemCount(); i++) {
            MediaItem item = controller.getMediaItemAt(i);
            if (item != null && item.localConfiguration != null
                    && item.localConfiguration.uri != null
                    && deletedUris.contains(item.localConfiguration.uri.toString())) {
                controller.pause();
                controller.clearMediaItems();
                return;
            }
        }
    }

    public void toggleShuffle() {
        if (controller == null) return;
        controller.setShuffleModeEnabled(!controller.getShuffleModeEnabled());
    }

    public boolean isShuffleOn() {
        return controller != null && controller.getShuffleModeEnabled();
    }

    /** Cycles repeat all -> repeat one -> off, like other music apps. */
    public void cycleRepeat() {
        if (controller == null) return;
        int mode = controller.getRepeatMode();
        if (mode == Player.REPEAT_MODE_ALL) {
            controller.setRepeatMode(Player.REPEAT_MODE_ONE);
        } else if (mode == Player.REPEAT_MODE_ONE) {
            controller.setRepeatMode(Player.REPEAT_MODE_OFF);
        } else {
            controller.setRepeatMode(Player.REPEAT_MODE_ALL);
        }
    }

    public int repeatMode() {
        return controller == null ? Player.REPEAT_MODE_ALL : controller.getRepeatMode();
    }

    // ---------------------------------------------------------------- state

    @Nullable
    public MediaController controller() {
        return controller;
    }

    public boolean isConnected() {
        return controller != null;
    }

    public boolean hasQueue() {
        return controller != null && controller.getMediaItemCount() > 0;
    }

    public boolean isPlaying() {
        return controller != null && controller.isPlaying();
    }

    public long positionMs() {
        return controller == null ? 0 : Math.max(0, controller.getCurrentPosition());
    }

    public long durationMs() {
        if (controller == null) return 0;
        long duration = controller.getDuration();
        return duration > 0 ? duration : 0;
    }

    public static String titleOf(@Nullable MediaItem item) {
        if (item == null || item.mediaMetadata.title == null) return "Unknown song";
        return item.mediaMetadata.title.toString();
    }

    public static String artistOf(@Nullable MediaItem item) {
        if (item == null || item.mediaMetadata.artist == null) return "";
        return item.mediaMetadata.artist.toString();
    }

    // ---------------------------------------------------------------- artwork

    /**
     * Media3 loads artwork from a URI, so the generated cover lives in the
     * cache. Sending a bitmap per song through Binder would blow the
     * transaction limit on large libraries.
     */
    @Nullable
    private Uri artworkUri() {
        if (artworkUri != null) return artworkUri;
        File file = new File(context.getCacheDir(), "vidora_music_art.png");
        if (!file.exists() || file.length() == 0) {
            try {
                writeArtwork(file);
            } catch (Exception e) {
                return null;
            }
        }
        artworkUri = Uri.fromFile(file);
        return artworkUri;
    }

    private void writeArtwork(File file) throws Exception {
        int size = 512;
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, size, size,
                0xFFB39DFF, 0xFF5B3DE0, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, size, size, paint);
        Drawable note = ContextCompat.getDrawable(context, R.drawable.ic_music_art);
        if (note != null) {
            int inset = size / 4;
            note.setBounds(inset, inset, size - inset, size - inset);
            note.draw(canvas);
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally {
            bitmap.recycle();
        }
    }
}
