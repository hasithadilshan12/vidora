package com.vidora.player.main;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.media3.common.MediaItem;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.vidora.player.R;
import com.vidora.player.browser.BrowserFragment;
import com.vidora.player.download.DownloadDialog;
import com.vidora.player.download.DownloadsFragment;
import com.vidora.player.library.LibraryFragment;
import com.vidora.player.music.MusicController;
import com.vidora.player.music.NowPlayingActivity;
import com.vidora.player.settings.SettingsFragment;

import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements MusicController.Listener {

    private final Map<Integer, Fragment> fragments = new HashMap<>();
    private int currentId = R.id.nav_library;
    private static final String KEY_TAB = "current_tab";
    private static final String KEY_HANDLED_URL = "handled_url";
    private String handledUrl;

    private MusicController music;
    private View miniPlayer;
    private TextView miniTitle;
    private TextView miniArtist;
    private ImageButton miniPlay;
    private ProgressBar miniProgress;

    private final Handler miniHandler = new Handler(Looper.getMainLooper());
    private final Runnable miniTicker = new Runnable() {
        @Override
        public void run() {
            updateMiniProgress();
            miniHandler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Android 15 forces edge-to-edge for apps targeting 35. We draw edge-to-edge
        // everywhere and add the bar sizes to our own views below, so the first
        // screen can never start under the status bar.
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        applySystemBarInsets();
        setupMiniPlayer();

        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        nav.setOnItemSelectedListener(item -> {
            switchTo(item.getItemId());
            return true;
        });

        if (savedInstanceState == null) {
            switchTo(R.id.nav_library);
            handleIntent(getIntent());
        } else {
            restoreFragments();
            currentId = savedInstanceState.getInt(KEY_TAB, R.id.nav_library);
            switchTo(currentId);
            String intentUrl = viewUrl(getIntent());
            String handled = savedInstanceState.getString(KEY_HANDLED_URL);
            if (intentUrl != null && !intentUrl.equals(handled)) {
                openBrowser(intentUrl);
            }
        }

        getOnBackPressedDispatcher().addCallback(this,
                new androidx.activity.OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (currentId == R.id.nav_browser) {
                            Fragment fragment = fragments.get(R.id.nav_browser);
                            if (fragment instanceof BrowserFragment
                                    && ((BrowserFragment) fragment).handleBack()) {
                                return;
                            }
                        }
                        if (currentId != R.id.nav_library) {
                            selectTab(R.id.nav_library);
                            return;
                        }
                        setEnabled(false);
                        getOnBackPressedDispatcher().onBackPressed();
                    }
                });
    }

    /**
     * Keeps the tab content below the status bar and the bottom navigation above
     * the system navigation bar, while their backgrounds still fill those areas.
     */
    private void applySystemBarInsets() {
        View root = findViewById(R.id.main_root);
        View content = findViewById(R.id.fragment_container);
        View bottomNav = findViewById(R.id.bottom_nav);

        // Remember the design paddings so repeated inset passes never add up.
        final int contentLeft = content.getPaddingLeft();
        final int contentTop = content.getPaddingTop();
        final int contentRight = content.getPaddingRight();
        final int navLeft = bottomNav.getPaddingLeft();
        final int navTop = bottomNav.getPaddingTop();
        final int navRight = bottomNav.getPaddingRight();
        final int navBottom = bottomNav.getPaddingBottom();

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            // displayCutout covers notches that are larger than the status bar.
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            content.setPadding(contentLeft + bars.left, contentTop + bars.top,
                    contentRight + bars.right, 0);
            bottomNav.setPadding(navLeft + bars.left, navTop,
                    navRight + bars.right, navBottom + bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(root);
    }

    private void setupMiniPlayer() {
        // The mini player is a small strip above the bottom navigation. It only
        // appears while a song queue is loaded, so it never blocks the library.
        music = MusicController.get(this);
        miniPlayer = findViewById(R.id.mini_player);
        miniTitle = findViewById(R.id.mini_title);
        miniArtist = findViewById(R.id.mini_artist);
        miniPlay = findViewById(R.id.mini_play);
        miniProgress = findViewById(R.id.mini_progress);
        ImageButton miniNext = findViewById(R.id.mini_next);
        // Tapping the strip opens the full "Now playing" screen.
        miniPlayer.setOnClickListener(v ->
                startActivity(new Intent(this, NowPlayingActivity.class)));
        miniPlay.setOnClickListener(v -> music.toggle());
        miniNext.setOnClickListener(v -> music.next());
        music.addListener(this);
    }

    @Override
    public void onMusicChanged() {
        // Called by MusicController whenever the queue or the playback state changes.
        updateMiniPlayer();
    }

    private void updateMiniPlayer() {
        if (miniPlayer == null) return;
        // No service connection or an empty queue means nothing to show.
        if (!music.isConnected() || !music.hasQueue()) {
            miniPlayer.setVisibility(View.GONE);
            return;
        }
        miniPlayer.setVisibility(View.VISIBLE);
        MediaItem item = music.controller() == null
                ? null : music.controller().getCurrentMediaItem();
        miniTitle.setText(MusicController.titleOf(item));
        String artist = MusicController.artistOf(item);
        miniArtist.setText(artist.isEmpty() ? getString(R.string.music_unknown_artist) : artist);
        miniPlay.setImageResource(music.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
        updateMiniProgress();
    }

    private void updateMiniProgress() {
        // The thin line above the navigation bar follows the song position.
        if (miniProgress == null || miniPlayer == null) return;
        if (miniPlayer.getVisibility() != View.VISIBLE) return;
        long duration = music.durationMs();
        if (duration <= 0) {
            miniProgress.setProgress(0);
            return;
        }
        miniProgress.setProgress((int) Math.min(1000, music.positionMs() * 1000 / duration));
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateMiniPlayer();
        miniHandler.removeCallbacks(miniTicker);
        miniHandler.post(miniTicker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        miniHandler.removeCallbacks(miniTicker);
    }

    @Override
    protected void onDestroy() {
        if (music != null) music.removeListener(this);
        super.onDestroy();
    }

    private Fragment createFragment(int id) {
        if (id == R.id.nav_library) return new LibraryFragment();
        if (id == R.id.nav_browser) return new BrowserFragment();
        if (id == R.id.nav_downloads) return new DownloadsFragment();
        return new SettingsFragment();
    }

    private void restoreFragments() {
        int[] ids = {R.id.nav_library, R.id.nav_browser, R.id.nav_downloads, R.id.nav_settings};
        for (int id : ids) {
            Fragment fragment = getSupportFragmentManager().findFragmentByTag("frag_" + id);
            if (fragment == null) {
                // FragmentManager may restore fragments without our tags after a process death.
                for (Fragment candidate : getSupportFragmentManager().getFragments()) {
                    if (candidate.getClass() == fragmentClassFor(id)) {
                        fragment = candidate;
                        break;
                    }
                }
            }
            if (fragment != null) fragments.put(id, fragment);
        }
    }

    private Class<? extends Fragment> fragmentClassFor(int id) {
        if (id == R.id.nav_library) return LibraryFragment.class;
        if (id == R.id.nav_browser) return BrowserFragment.class;
        if (id == R.id.nav_downloads) return DownloadsFragment.class;
        return SettingsFragment.class;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_TAB, currentId);
        if (handledUrl != null) outState.putString(KEY_HANDLED_URL, handledUrl);
    }

    private void switchTo(int id) {
        Fragment target = fragments.get(id);
        boolean othersHidden = true;
        for (Map.Entry<Integer, Fragment> entry : fragments.entrySet()) {
            if (entry.getKey() != id && entry.getValue().isAdded() && !entry.getValue().isHidden()) {
                othersHidden = false;
                break;
            }
        }
        if (target != null && target.isAdded() && !target.isHidden() && othersHidden) {
            currentId = id;
            return;
        }
        FragmentTransaction transaction = getSupportFragmentManager().beginTransaction();
        if (target == null) {
            target = createFragment(id);
            fragments.put(id, target);
            transaction.add(R.id.fragment_container, target, "frag_" + id);
        } else {
            transaction.show(target);
        }
        for (Map.Entry<Integer, Fragment> entry : fragments.entrySet()) {
            if (entry.getKey() != id && entry.getValue().isAdded()) {
                transaction.hide(entry.getValue());
            }
        }
        transaction.commit();
        currentId = id;
    }

    public void selectTab(int id) {
        BottomNavigationView nav = findViewById(R.id.bottom_nav);
        nav.setSelectedItemId(id);
    }

    public void openBrowser(String url) {
        selectTab(R.id.nav_browser);
        getSupportFragmentManager().executePendingTransactions();
        Fragment fragment = fragments.get(R.id.nav_browser);
        if (fragment instanceof BrowserFragment) {
            ((BrowserFragment) fragment).loadUrl(url);
        }
    }

    public void startDownload(String url) {
        DownloadDialog.show(this, url);
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        if ("downloads".equals(intent.getStringExtra("tab"))) {
            selectTab(R.id.nav_downloads);
            return;
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null) {
                String url = extractUrl(text);
                if (url != null) {
                    selectTab(R.id.nav_downloads);
                    getSupportFragmentManager().executePendingTransactions();
                    handleSharedUrl(url);
                }
            }
            return;
        }
        if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            String url = intent.getData().toString();
            handledUrl = url;
            openBrowser(url);
        }
    }

    private String viewUrl(Intent intent) {
        if (intent != null && Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            return intent.getData().toString();
        }
        return null;
    }

    private void handleSharedUrl(String url) {
        DownloadDialog.show(this, url);
    }

    private String extractUrl(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            int space = trimmed.indexOf(' ');
            return space > 0 ? trimmed.substring(0, space) : trimmed;
        }
        int start = trimmed.indexOf("http");
        if (start >= 0) {
            String sub = trimmed.substring(start);
            int space = sub.indexOf(' ');
            return space > 0 ? sub.substring(0, space) : sub;
        }
        return null;
    }
}
