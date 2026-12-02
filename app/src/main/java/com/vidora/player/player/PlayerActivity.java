package com.vidora.player.player;

import android.app.PictureInPictureParams;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.PlaybackHistory;
import com.vidora.player.data.Prefs;
import com.vidora.player.music.MusicController;
import com.vidora.player.util.FormatUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@UnstableApi
public class PlayerActivity extends AppCompatActivity {

    public static final String EXTRA_URI = "uri";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_FOLDER = "folder";
    public static final String EXTRA_AUDIO = "extra_audio";

    private PlayerView playerView;
    private ExoPlayer player;
    private View controls;
    private View gestureLayer;
    private View topBar;
    private View bottomBar;
    private View centerControls;
    private View lockedLayer;
    private View indicatorContainer;
    private ImageView indicatorIcon;
    private TextView indicatorText;
    private TextView seekPreview;
    private TextView txtTitle;
    private TextView txtPosition;
    private TextView txtDuration;
    private TextView btnSpeed;
    private SeekBar seekBar;
    private ImageButton btnPlayPause;
    private View audioArt;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Handler hideHandler = new Handler(Looper.getMainLooper());
    private AudioManager audioManager;
    private GestureDetector gestureDetector;

    private String uri;
    private String title;
    private long pendingSeekMs = -1;
    private long sleepEndTime = 0;
    private boolean locked;
    private boolean controlsVisible = true;
    private boolean scrubbing;
    private boolean draggingSeek;
    private boolean draggingVertical;
    private boolean leftSide;
    private boolean gestureDecided;
    private float downX;
    private float downY;
    private long seekStartPosition;
    private long previewPosition;
    private int startVolume;
    private float startBrightness;
    private float speed = 1f;
    private int resizeIndex = 0;
    private boolean inPip;
    private boolean audioOnly;
    private boolean boosting;

    private static final int[] RESIZE_MODES = {
            AspectRatioFrameLayout.RESIZE_MODE_FIT,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            AspectRatioFrameLayout.RESIZE_MODE_FILL
    };

    private final ActivityResultLauncher<String[]> subtitlePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uriResult -> {
                if (uriResult != null) {
                    try {
                        getContentResolver().takePersistableUriPermission(uriResult,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (Exception ignored) {
                    }
                    addExternalSubtitle(uriResult);
                }
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        uri = getIntent().getStringExtra(EXTRA_URI);
        title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title == null || title.isEmpty()) title = "Video";
        audioOnly = getIntent().getBooleanExtra(EXTRA_AUDIO, false);

        // Only one thing plays at a time: a video mutes the music queue.
        if (!audioOnly) {
            MusicController.get(this).pauseIfPlaying();
        }

        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowInsetsControllerCompat insets = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        insets.hide(WindowInsetsCompat.Type.systemBars());
        insets.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);

        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);

        playerView = findViewById(R.id.player_view);
        controls = findViewById(R.id.controls_container);
        gestureLayer = findViewById(R.id.gesture_layer);
        topBar = findViewById(R.id.top_bar);
        bottomBar = findViewById(R.id.bottom_bar);
        centerControls = findViewById(R.id.center_controls);
        lockedLayer = findViewById(R.id.locked_layer);
        indicatorContainer = findViewById(R.id.indicator_container);
        indicatorIcon = findViewById(R.id.indicator_icon);
        indicatorText = findViewById(R.id.indicator_text);
        seekPreview = findViewById(R.id.seek_preview);
        txtTitle = findViewById(R.id.txt_title);
        txtPosition = findViewById(R.id.txt_position);
        txtDuration = findViewById(R.id.txt_duration);
        btnSpeed = findViewById(R.id.btn_speed);
        seekBar = findViewById(R.id.seek_bar);
        btnPlayPause = findViewById(R.id.btn_play_pause);
        audioArt = findViewById(R.id.audio_art);
        if (audioOnly
                && getResources().getConfiguration().orientation
                != Configuration.ORIENTATION_LANDSCAPE) {
            audioArt.setVisibility(View.VISIBLE);
        }
        if (audioOnly) {
            findViewById(R.id.btn_pip).setVisibility(View.GONE);
        }

        txtTitle.setText(title);

        player = new ExoPlayer.Builder(this).build();
        player.setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(), true);
        playerView.setPlayer(player);
        playerView.setUseController(false);

        speed = Prefs.getDefaultSpeed();
        player.setPlaybackSpeed(speed);
        updateSpeedLabel();

        MediaItem item = MediaItem.fromUri(uri);
        player.setMediaItem(item);
        player.prepare();
        player.setPlayWhenReady(true);

        loadResumePosition();

        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    if (pendingSeekMs > 0) {
                        player.seekTo(pendingSeekMs);
                        Toast.makeText(PlayerActivity.this,
                                "Resumed from " + FormatUtils.time(pendingSeekMs),
                                Toast.LENGTH_SHORT).show();
                        pendingSeekMs = -1;
                    }
                    updateUi();
                    updateAudioArt();
                } else if (state == Player.STATE_ENDED) {
                    showControls();
                }
            }

            @Override
            public void onTracksChanged(@NonNull Tracks tracks) {
                updateAudioArt();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                btnPlayPause.setImageResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
                if (isPlaying) {
                    scheduleHide(4000);
                } else {
                    showControls();
                }
            }
        });

        setupControls();
        setupGestures();
        setupInsets();
        startProgressUpdates();
        scheduleHide(4000);
    }

    private void setupInsets() {
        final View root = findViewById(android.R.id.content);
        final int topLeft = topBar.getPaddingLeft();
        final int topRight = topBar.getPaddingRight();
        final int topTop = topBar.getPaddingTop();
        final int topBottom = topBar.getPaddingBottom();
        final int bottomLeft = bottomBar.getPaddingLeft();
        final int bottomRight = bottomBar.getPaddingRight();
        final int bottomTop = bottomBar.getPaddingTop();
        final int bottomBottom = bottomBar.getPaddingBottom();
        final float density = getResources().getDisplayMetrics().density;
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets gestures = windowInsets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures());
            int left = Math.max(bars.left, gestures.left);
            int right = Math.max(bars.right, gestures.right);
            topBar.setPadding(topLeft + left, topTop + bars.top, topRight + right, topBottom);
            int bottom = Math.max(bars.bottom, gestures.bottom);
            bottomBar.setPadding(bottomLeft + left, bottomTop, bottomRight + right,
                    bottomBottom + Math.max(bottom, Math.round(10 * density)));
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void setupControls() {
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        btnPlayPause.setOnClickListener(v -> {
            if (player.getPlaybackState() == Player.STATE_ENDED) {
                player.seekTo(0);
                player.play();
            } else if (player.isPlaying()) {
                player.pause();
            } else {
                player.play();
            }
        });

        findViewById(R.id.btn_replay).setOnClickListener(v -> seekBy(-10_000));
        findViewById(R.id.btn_forward).setOnClickListener(v -> seekBy(10_000));

        btnSpeed.setOnClickListener(v -> showSpeedDialog());

        findViewById(R.id.btn_subtitles).setOnClickListener(v -> showSubtitleDialog());
        findViewById(R.id.btn_audio).setOnClickListener(v -> showAudioDialog());
        findViewById(R.id.btn_lock).setOnClickListener(v -> setLocked(true));
        findViewById(R.id.btn_unlock).setOnClickListener(v -> setLocked(false));
        findViewById(R.id.btn_rotate).setOnClickListener(v -> toggleOrientation());
        findViewById(R.id.btn_resize).setOnClickListener(v -> cycleResize());
        findViewById(R.id.btn_pip).setOnClickListener(v -> enterPip());
        findViewById(R.id.btn_more).setOnClickListener(this::showMoreMenu);

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) {
                    long duration = player.getDuration();
                    if (duration > 0) {
                        txtPosition.setText(FormatUtils.time(duration * progress / 1000));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                scrubbing = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                scrubbing = false;
                long duration = player.getDuration();
                if (duration > 0) {
                    player.seekTo(duration * seekBar.getProgress() / 1000);
                }
                scheduleHide(3000);
            }
        });
    }

    private void setupGestures() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                toggleControls();
                return true;
            }

            @Override
            public boolean onDoubleTap(@NonNull MotionEvent e) {
                float half = getWindow().getDecorView().getWidth() / 2f;
                if (e.getX() < half) {
                    seekBy(-10_000);
                    flashIndicator(R.drawable.ic_replay, "-10s");
                } else {
                    seekBy(10_000);
                    flashIndicator(R.drawable.ic_forward, "+10s");
                }
                return true;
            }

            @Override
            public void onLongPress(@NonNull MotionEvent e) {
                // Modern player behaviour: hold anywhere for 2x, release to
                // return to the chosen playback speed.
                if (locked || player == null || boosting
                        || draggingSeek || draggingVertical) {
                    return;
                }
                boosting = true;
                player.setPlaybackSpeed(2f);
                btnSpeed.setText("2.0x");
                showIndicator(R.drawable.ic_boost, "2× speed");
            }
        });

        gestureLayer.setOnTouchListener((v, event) -> {
            if (locked) return false;
            gestureDetector.onTouchEvent(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    gestureDecided = false;
                    draggingSeek = false;
                    draggingVertical = false;
                    seekStartPosition = player.getCurrentPosition();
                    previewPosition = seekStartPosition;
                    startVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                    startBrightness = getWindow().getAttributes().screenBrightness;
                    if (startBrightness < 0) startBrightness = 0.5f;
                    leftSide = downX < v.getWidth() / 2f;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!gestureDecided) {
                        float dx = Math.abs(event.getX() - downX);
                        float dy = Math.abs(event.getY() - downY);
                        if (dx > 24 && dx > dy) {
                            gestureDecided = true;
                            draggingSeek = true;
                            showControls();
                        } else if (dy > 24 && dy > dx) {
                            gestureDecided = true;
                            draggingVertical = true;
                        }
                    }
                    if (draggingSeek) {
                        long duration = player.getDuration();
                        if (duration > 0) {
                            float delta = (event.getX() - downX) / v.getWidth() * duration;
                            previewPosition = Math.max(0, Math.min(duration,
                                    seekStartPosition + (long) delta));
                            seekPreview.setVisibility(View.VISIBLE);
                            seekPreview.setText(FormatUtils.time(previewPosition)
                                    + " / " + FormatUtils.time(duration));
                        }
                    } else if (draggingVertical) {
                        float delta = (downY - event.getY()) / (v.getHeight() * 0.8f);
                        if (leftSide) {
                            float value = Math.max(0.02f, Math.min(1f, startBrightness + delta));
                            setBrightness(value);
                            showIndicator(R.drawable.ic_brightness, Math.round(value * 100) + "%");
                        } else {
                            int max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                            int value = Math.max(0, Math.min(max,
                                    startVolume + Math.round(delta * max)));
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                            showIndicator(R.drawable.ic_volume,
                                    Math.round(value * 100f / max) + "%");
                        }
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    stopBoost();
                    if (draggingSeek) {
                        player.seekTo(previewPosition);
                        seekPreview.setVisibility(View.GONE);
                        scheduleHide(3000);
                    }
                    draggingSeek = false;
                    draggingVertical = false;
                    gestureDecided = false;
                    hideIndicatorDelayed();
                    break;
                default:
                    break;
            }
            return true;
        });
    }

    private void loadResumePosition() {
        if (!Prefs.isResumePlayback()) return;
        AppDatabase.run(() -> {
            PlaybackHistory history = AppDatabase.get().history().find(uri);
            if (history == null || history.positionMs <= 5000) return;
            long position = history.positionMs;
            runOnUiThread(() -> applyResumePosition(position));
        });
    }

    private void applyResumePosition(long positionMs) {
        if (player == null) return;
        long duration = player.getDuration();
        if (duration > 0 && positionMs >= duration - 3000) return;
        if (player.getPlaybackState() == Player.STATE_READY) {
            // The player became ready before the database answered.
            if (player.getCurrentPosition() < 3000) {
                player.seekTo(positionMs);
                Toast.makeText(this, "Resumed from " + FormatUtils.time(positionMs),
                        Toast.LENGTH_SHORT).show();
            }
        } else if (pendingSeekMs < 0) {
            pendingSeekMs = positionMs;
        }
    }

    private void savePosition() {
        if (uri == null || player == null) return;
        long position = player.getCurrentPosition();
        long duration = player.getDuration();
        if (duration < 0) duration = 0;
        final String key = uri;
        // Near the end there is nothing worth resuming - clear the entry instead.
        if (duration > 0 && position >= duration - 3000) {
            AppDatabase.run(() -> AppDatabase.get().history().delete(key));
            return;
        }
        if (position < 2000) return;
        final long pos = position;
        final long dur = duration;
        AppDatabase.run(() -> AppDatabase.get().history()
                .upsert(new PlaybackHistory(key, title, pos, dur)));
    }

    private void startProgressUpdates() {
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateUi();
                checkSleepTimer();
                handler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void updateUi() {
        if (player == null) return;
        long duration = player.getDuration();
        long position = player.getCurrentPosition();
        if (duration > 0) {
            txtDuration.setText(FormatUtils.time(duration));
            txtPosition.setText(FormatUtils.time(position));
            if (!scrubbing) {
                seekBar.setProgress((int) (position * 1000 / duration));
            }
            long buffered = player.getBufferedPosition();
            seekBar.setSecondaryProgress((int) (buffered * 1000 / duration));
        } else {
            txtDuration.setText("--:--");
        }
        btnPlayPause.setImageResource(player.isPlaying()
                ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private void updateAudioArt() {
        if (audioArt == null || player == null) return;
        Tracks tracks = player.getCurrentTracks();
        if (tracks.getGroups().isEmpty()) return;
        boolean hasVideo = hasVideoTrack();
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        audioArt.setVisibility(!hasVideo && !landscape ? View.VISIBLE : View.GONE);
        // Songs live in the media notification, not in a PiP window.
        View pip = findViewById(R.id.btn_pip);
        if (pip != null) pip.setVisibility(hasVideo ? View.VISIBLE : View.GONE);
    }

    /** Ends the hold-to-boost 2x mode and restores the user's chosen speed. */
    private void stopBoost() {
        if (!boosting) return;
        boosting = false;
        if (player != null) player.setPlaybackSpeed(speed);
        updateSpeedLabel();
        indicatorContainer.setVisibility(View.GONE);
    }

    private boolean hasVideoTrack() {
        if (player == null) return false;
        for (Tracks.Group group : player.getCurrentTracks().getGroups()) {
            if (group.getType() == C.TRACK_TYPE_VIDEO && group.isSelected()) return true;
        }
        return false;
    }

    private void seekBy(long deltaMs) {
        long duration = player.getDuration();
        long target = player.getCurrentPosition() + deltaMs;
        if (duration > 0) target = Math.min(target, duration);
        player.seekTo(Math.max(0, target));
        updateUi();
        showControls();
    }

    private void toggleControls() {
        if (locked) return;
        if (controlsVisible) {
            hideControls();
        } else {
            showControls();
            scheduleHide(4000);
        }
    }

    private void showControls() {
        controlsVisible = true;
        controls.animate().alpha(1f).setDuration(160).withEndAction(() -> {
            controls.setVisibility(View.VISIBLE);
        }).start();
        controls.setVisibility(View.VISIBLE);
    }

    private void hideControls() {
        controlsVisible = false;
        controls.animate().alpha(0f).setDuration(200).withEndAction(() -> {
            if (!controlsVisible) controls.setVisibility(View.INVISIBLE);
        }).start();
        WindowInsetsControllerCompat insets = WindowCompat.getInsetsController(
                getWindow(), getWindow().getDecorView());
        insets.hide(WindowInsetsCompat.Type.systemBars());
    }

    private void scheduleHide(long delayMs) {
        hideHandler.removeCallbacksAndMessages(null);
        hideHandler.postDelayed(() -> {
            if (player != null && player.isPlaying() && !scrubbing && !locked) {
                hideControls();
            }
        }, delayMs);
    }

    private void setLocked(boolean value) {
        locked = value;
        if (value) {
            hideControls();
            controls.setVisibility(View.GONE);
            lockedLayer.setVisibility(View.VISIBLE);
        } else {
            lockedLayer.setVisibility(View.GONE);
            controls.setVisibility(View.VISIBLE);
            showControls();
            scheduleHide(3000);
        }
        Toast.makeText(this, value ? "Controls locked" : "Controls unlocked",
                Toast.LENGTH_SHORT).show();
    }

    private void toggleOrientation() {
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
        scheduleHide(3000);
    }

    private void cycleResize() {
        resizeIndex = (resizeIndex + 1) % RESIZE_MODES.length;
        playerView.setResizeMode(RESIZE_MODES[resizeIndex]);
        String[] labels = {"Fit to screen", "Zoom to fill", "Stretch to fill"};
        Toast.makeText(this, labels[resizeIndex], Toast.LENGTH_SHORT).show();
        scheduleHide(3000);
    }

    private void showMoreMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, "Picture-in-picture");
        menu.getMenu().add(0, 2, 1, "Sleep timer");
        menu.getMenu().add(0, 3, 2, "Aspect ratio");
        menu.getMenu().add(0, 4, 3, "Lock controls");
        menu.getMenu().add(0, 5, 4, "Playback speed");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1:
                    enterPip();
                    return true;
                case 2:
                    showSleepTimerDialog();
                    return true;
                case 3:
                    cycleResize();
                    return true;
                case 4:
                    setLocked(true);
                    return true;
                case 5:
                    showSpeedDialog();
                    return true;
                default:
                    return false;
            }
        });
        menu.show();
    }

    private void showSpeedDialog() {
        final float[] speeds = {0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f};
        String[] labels = new String[speeds.length];
        int checked = 3;
        for (int i = 0; i < speeds.length; i++) {
            labels[i] = (speeds[i] == 1f ? "Normal (1.0×)" : speeds[i] + "×");
            if (Math.abs(speeds[i] - speed) < 0.01f) checked = i;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Playback speed")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    speed = speeds[which];
                    player.setPlaybackSpeed(speed);
                    Prefs.setDefaultSpeed(speed);
                    updateSpeedLabel();
                    dialog.dismiss();
                })
                .show();
    }

    private void updateSpeedLabel() {
        btnSpeed.setText(String.format(Locale.US, "%.2f×", speed).replace(".00", ".0"));
    }

    private void showSubtitleDialog() {
        Tracks tracks = player.getCurrentTracks();
        List<String> labels = new ArrayList<>();
        List<String> languages = new ArrayList<>();
        labels.add("Off");
        languages.add("");
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_TEXT) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                androidx.media3.common.Format format = group.getTrackFormat(i);
                String label = format.label != null ? format.label
                        : format.language != null ? format.language : "Subtitle " + (labels.size());
                labels.add(label);
                languages.add(format.language != null ? format.language : "");
            }
        }
        labels.add("Open subtitle file…");
        languages.add(null);

        String[] items = labels.toArray(new String[0]);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Subtitles")
                .setItems(items, (dialog, which) -> {
                    if (which == items.length - 1) {
                        subtitlePicker.launch(new String[]{"*/*"});
                    } else if (which == 0) {
                        applyTrackSelection(C.TRACK_TYPE_TEXT, true, "");
                    } else {
                        applyTrackSelection(C.TRACK_TYPE_TEXT, false, languages.get(which));
                    }
                })
                .show();
    }

    private void showAudioDialog() {
        Tracks tracks = player.getCurrentTracks();
        List<String> labels = new ArrayList<>();
        List<String> languages = new ArrayList<>();
        for (Tracks.Group group : tracks.getGroups()) {
            if (group.getType() != C.TRACK_TYPE_AUDIO) continue;
            for (int i = 0; i < group.length; i++) {
                if (!group.isTrackSupported(i)) continue;
                androidx.media3.common.Format format = group.getTrackFormat(i);
                String label = format.label != null ? format.label
                        : format.language != null ? format.language : "Track " + (labels.size());
                if (format.channelCount > 0) label += " · " + format.channelCount + "ch";
                labels.add(label);
                languages.add(format.language != null ? format.language : "");
            }
        }
        if (labels.isEmpty()) {
            Toast.makeText(this, "No selectable audio tracks", Toast.LENGTH_SHORT).show();
            return;
        }
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Audio track")
                .setItems(labels.toArray(new String[0]), (dialog, which) ->
                        applyTrackSelection(C.TRACK_TYPE_AUDIO, false, languages.get(which)))
                .show();
    }

    private void applyTrackSelection(int trackType, boolean disabled, String language) {
        androidx.media3.common.TrackSelectionParameters.Builder builder =
                player.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(trackType, disabled);
        if (!language.isEmpty()) {
            if (trackType == C.TRACK_TYPE_TEXT) {
                builder.setPreferredTextLanguage(language);
            } else {
                builder.setPreferredAudioLanguage(language);
            }
        }
        player.setTrackSelectionParameters(builder.build());
    }

    private void addExternalSubtitle(Uri subtitleUri) {
        long position = player.getCurrentPosition();
        String mime = MimeTypes.APPLICATION_SUBRIP;
        String name = subtitleUri.toString().toLowerCase(Locale.US);
        if (name.endsWith(".vtt")) mime = MimeTypes.TEXT_VTT;
        if (name.endsWith(".ssa") || name.endsWith(".ass")) mime = MimeTypes.TEXT_SSA;

        MediaItem.SubtitleConfiguration subtitle =
                new MediaItem.SubtitleConfiguration.Builder(subtitleUri)
                        .setMimeType(mime)
                        .setLanguage("und")
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .build();

        MediaItem.Builder builder = new MediaItem.Builder()
                .setUri(uri)
                .setSubtitleConfigurations(java.util.Collections.singletonList(subtitle));
        player.setMediaItem(builder.build(), position);
        player.prepare();
        player.play();
        Toast.makeText(this, "Subtitle loaded", Toast.LENGTH_SHORT).show();
    }

    private void showSleepTimerDialog() {
        String[] items = {"Off", "10 minutes", "15 minutes", "30 minutes", "45 minutes", "60 minutes"};
        long[] minutes = {0, 10, 15, 30, 45, 60};
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Sleep timer")
                .setItems(items, (dialog, which) -> {
                    if (minutes[which] == 0) {
                        sleepEndTime = 0;
                        Toast.makeText(this, "Sleep timer off", Toast.LENGTH_SHORT).show();
                    } else {
                        sleepEndTime = System.currentTimeMillis() + minutes[which] * 60_000;
                        Toast.makeText(this, "Pausing in " + minutes[which] + " min",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .show();
    }

    private void checkSleepTimer() {
        if (sleepEndTime > 0 && System.currentTimeMillis() >= sleepEndTime) {
            sleepEndTime = 0;
            player.pause();
            Toast.makeText(this, "Sleep timer: playback paused", Toast.LENGTH_LONG).show();
        }
    }

    private void setBrightness(float value) {
        WindowManager.LayoutParams params = getWindow().getAttributes();
        params.screenBrightness = Math.max(0.02f, Math.min(1f, value));
        getWindow().setAttributes(params);
    }

    private void showIndicator(int icon, String text) {
        indicatorIcon.setImageResource(icon);
        indicatorText.setText(text);
        indicatorContainer.setVisibility(View.VISIBLE);
    }

    private void flashIndicator(int icon, String text) {
        showIndicator(icon, text);
        indicatorContainer.setAlpha(1f);
        hideIndicatorDelayed();
    }

    private void hideIndicatorDelayed() {
        handler.postDelayed(() -> {
            if (!draggingVertical) indicatorContainer.setVisibility(View.GONE);
        }, 700);
    }

    private void enterPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PictureInPictureParams.Builder builder = new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9));
            enterPictureInPictureMode(builder.build());
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            enterPictureInPictureMode();
        } else {
            Toast.makeText(this, "Picture-in-picture requires Android 7.0+",
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode,
                                                 @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        inPip = isInPictureInPictureMode;
        if (isInPictureInPictureMode) {
            controls.setVisibility(View.GONE);
            lockedLayer.setVisibility(View.GONE);
        } else {
            showControls();
            scheduleHide(3000);
        }
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && player != null
                && player.isPlaying() && !audioOnly && hasVideoTrack()
                && !inPip && !isFinishing()) {
            enterPip();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopBoost();
        savePosition();
        if (!isInPictureInPictureMode() && !audioOnly && !Prefs.isBackgroundAudio()) {
            player.pause();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!inPip) {
            savePosition();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        hideHandler.removeCallbacksAndMessages(null);
        if (player != null) {
            savePosition();
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
