package com.vidora.player.music;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;

import com.google.android.material.appbar.MaterialToolbar;
import com.vidora.player.R;
import com.vidora.player.main.MainActivity;
import com.vidora.player.util.FormatUtils;
import com.vidora.player.util.InsetsUtils;

/**
 * Full music screen driven by {@link MusicController}. The audio itself belongs
 * to MusicService, so this activity can be closed without stopping the song.
 */
public class NowPlayingActivity extends AppCompatActivity implements MusicController.Listener {

    private final Handler handler = new Handler(Looper.getMainLooper());

    private MusicController music;
    private TextView txtTitle;
    private TextView txtArtist;
    private TextView txtPosition;
    private TextView txtDuration;
    private ImageButton btnPlay;
    private ImageButton btnShuffle;
    private ImageButton btnRepeat;
    private TextView txtMode;
    private SeekBar seekBar;
    private boolean scrubbing;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_now_playing);
        InsetsUtils.applySystemBars(findViewById(R.id.root));

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> closePlayer());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                closePlayer();
            }
        });

        txtTitle = findViewById(R.id.txt_title);
        txtArtist = findViewById(R.id.txt_artist);
        txtPosition = findViewById(R.id.txt_position);
        txtDuration = findViewById(R.id.txt_duration);
        btnPlay = findViewById(R.id.btn_play);
        seekBar = findViewById(R.id.seek_bar);

        music = MusicController.get(this);

        findViewById(R.id.btn_next).setOnClickListener(v -> music.next());
        findViewById(R.id.btn_previous).setOnClickListener(v -> music.previous());
        findViewById(R.id.btn_shuffle).setOnClickListener(v -> music.toggleShuffle());
        findViewById(R.id.btn_repeat).setOnClickListener(v -> music.cycleRepeat());
        btnShuffle = findViewById(R.id.btn_shuffle);
        btnRepeat = findViewById(R.id.btn_repeat);
        txtMode = findViewById(R.id.txt_mode);
        btnPlay.setOnClickListener(v -> music.toggle());
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    long duration = music.durationMs();
                    if (duration > 0) {
                        txtPosition.setText(FormatUtils.time(duration * progress / 1000));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                scrubbing = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                scrubbing = false;
                long duration = music.durationMs();
                if (duration > 0) {
                    music.seekTo(duration * bar.getProgress() / 1000);
                }
            }
        });

        music.addListener(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateProgress();
                handler.postDelayed(this, 500);
            }
        }, 500);
        update();
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacksAndMessages(null);
    }

    @Override
    protected void onDestroy() {
        if (music != null) music.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onMusicChanged() {
        update();
    }

    /**
     * Opened from the notification the player sits alone in the task; Back then
     * lands on the library instead of the launcher.
     */
    private void closePlayer() {
        if (isTaskRoot()) {
            startActivity(new Intent(this, MainActivity.class));
        }
        finish();
    }

    private void update() {
        if (!music.isConnected()) return;
        if (!music.hasQueue()) {
            finish();
            return;
        }
        MediaItem item = music.controller() == null
                ? null : music.controller().getCurrentMediaItem();
        txtTitle.setText(MusicController.titleOf(item));
        String artist = MusicController.artistOf(item);
        txtArtist.setText(artist.isEmpty() ? getString(R.string.music_unknown_artist) : artist);
        btnPlay.setImageResource(music.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        updateModes();
        updateProgress();
    }

    private void updateModes() {
        int repeat = music.repeatMode();
        btnRepeat.setImageResource(repeat == Player.REPEAT_MODE_ONE
                ? R.drawable.ic_repeat_one : R.drawable.ic_repeat);
        btnRepeat.setAlpha(repeat == Player.REPEAT_MODE_OFF ? 0.4f : 1f);
        btnShuffle.setAlpha(music.isShuffleOn() ? 1f : 0.4f);

        int label = repeat == Player.REPEAT_MODE_ONE ? R.string.music_repeat_one
                : repeat == Player.REPEAT_MODE_OFF ? R.string.music_repeat_off
                : R.string.music_repeat_all;
        String text = getString(label);
        if (music.isShuffleOn()) {
            text = text + " · " + getString(R.string.music_shuffle_on);
        }
        txtMode.setText(text);
    }

    private void updateProgress() {
        if (scrubbing) return;
        long duration = music.durationMs();
        long position = music.positionMs();
        txtPosition.setText(FormatUtils.time(position));
        if (duration > 0) {
            txtDuration.setText(FormatUtils.time(duration));
            seekBar.setProgress((int) (position * 1000 / duration));
        } else {
            txtDuration.setText("--:--");
            seekBar.setProgress(0);
        }
        btnPlay.setImageResource(music.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
    }
}
