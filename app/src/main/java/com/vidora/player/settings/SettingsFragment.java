package com.vidora.player.settings;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.vidora.player.R;
import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Prefs;
import com.vidora.player.util.FormatUtils;
import com.vidora.player.util.PermissionUtils;

import java.io.File;
import java.util.Locale;

/**
 * Settings tab: theme, playback, library, downloads, browser home, storage
 * cleanup and the about/legal dialogs. Everything is stored through Prefs.
 */
public class SettingsFragment extends Fragment {

    private TextView txtTheme;
    private TextView txtSpeed;
    private TextView txtConcurrent;
    private TextView txtFolder;
    private TextView txtHome;
    private TextView txtCache;
    private MaterialSwitch switchResume;
    private MaterialSwitch switchBackground;
    private MaterialSwitch switchWifi;
    private MaterialSwitch switchNotifications;
    private TextView txtVersion;
    private final ActivityResultLauncher<Uri> folderPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocumentTree(), uri -> {
                if (uri == null) return;
                try {
                    requireContext().getContentResolver().takePersistableUriPermission(uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) {
                }
                Prefs.setDownloadDir(uri.toString());
                updateLabels();
                Toast.makeText(requireContext(), "Download folder updated",
                        Toast.LENGTH_SHORT).show();
            });

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    switchNotifications.setChecked(false);
                    Prefs.setDownloadNotifications(false);
                    Toast.makeText(requireContext(),
                            "Notification permission denied", Toast.LENGTH_SHORT).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        txtTheme = view.findViewById(R.id.txt_theme);
        txtSpeed = view.findViewById(R.id.txt_speed);
        txtConcurrent = view.findViewById(R.id.txt_concurrent);
        txtFolder = view.findViewById(R.id.txt_folder);
        txtHome = view.findViewById(R.id.txt_home);
        txtCache = view.findViewById(R.id.txt_cache);
        txtVersion = view.findViewById(R.id.txt_version);
        switchResume = view.findViewById(R.id.switch_resume);
        switchBackground = view.findViewById(R.id.switch_background);
        switchWifi = view.findViewById(R.id.switch_wifi);
        switchNotifications = view.findViewById(R.id.switch_notifications);

        setupSwitches();
        setupRows(view);
        updateLabels();
    }

    private void setupSwitches() {
        switchResume.setChecked(Prefs.isResumePlayback());
        switchResume.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setResumePlayback(isChecked));

        switchBackground.setChecked(Prefs.isBackgroundAudio());
        switchBackground.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setBackgroundAudio(isChecked));

        switchWifi.setChecked(Prefs.isWifiOnly());
        switchWifi.setOnCheckedChangeListener((buttonView, isChecked) ->
                Prefs.setWifiOnly(isChecked));

        switchNotifications.setChecked(Prefs.isDownloadNotifications());
        switchNotifications.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked && Build.VERSION.SDK_INT >= 33
                    && !PermissionUtils.hasNotificationPermission(requireContext())) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
                Prefs.setDownloadNotifications(true);
            } else {
                Prefs.setDownloadNotifications(isChecked);
            }
        });
    }

    private void setupRows(View view) {
        view.findViewById(R.id.row_theme).setOnClickListener(v -> showThemeDialog());
        view.findViewById(R.id.row_speed).setOnClickListener(v -> showSpeedDialog());
        view.findViewById(R.id.row_concurrent).setOnClickListener(v -> showConcurrentDialog());
        view.findViewById(R.id.row_folder).setOnClickListener(v -> showFolderDialog());
        view.findViewById(R.id.row_home).setOnClickListener(v -> showHomeDialog());
        view.findViewById(R.id.row_clear_history).setOnClickListener(v -> confirmClearHistory());
        view.findViewById(R.id.row_clear_browser).setOnClickListener(v -> confirmClearBrowser());
        view.findViewById(R.id.row_clear_cache).setOnClickListener(v -> clearCache());
        view.findViewById(R.id.row_clear_downloads).setOnClickListener(v -> confirmClearDownloads());
        view.findViewById(R.id.row_version).setOnClickListener(v -> showAbout());
        view.findViewById(R.id.row_legal).setOnClickListener(v -> showLegal());
    }

    private void updateLabels() {
        if (txtTheme == null) return;
        String[] themeNames = {"System default", "Light", "Dark"};
        txtTheme.setText(themeNames[Prefs.getThemeMode()]);
        txtSpeed.setText(trimSpeed(Prefs.getDefaultSpeed()));
        txtConcurrent.setText(Prefs.getMaxConcurrentDownloads() + " at a time");
        String dir = Prefs.getDownloadDir();
        txtFolder.setText(dir == null || dir.isEmpty() ? "Movies / Vidora" : "Custom folder");
        txtHome.setText(Prefs.getBrowserHome());
        txtCache.setText(cacheSize() + " used");
        if (txtVersion != null) txtVersion.setText("Version " + versionName());
    }

    private String versionName() {
        try {
            return requireContext().getPackageManager()
                    .getPackageInfo(requireContext().getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private String trimSpeed(float speed) {
        if (Math.abs(speed - Math.round(speed)) < 0.01f) {
            return String.format(Locale.US, "%.1f×", speed);
        }
        return String.format(Locale.US, "%.2f×", speed);
    }

    private void showThemeDialog() {
        String[] items = {"System default", "Light", "Dark"};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Theme")
                .setSingleChoiceItems(items, Prefs.getThemeMode(), (dialog, which) -> {
                    Prefs.setThemeMode(which);
                    dialog.dismiss();
                    requireActivity().recreate();
                })
                .show();
    }

    private void showSpeedDialog() {
        final float[] values = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        String[] labels = {"0.5×", "0.75×", "Normal (1.0×)", "1.25×", "1.5×", "2×"};
        int checked = 2;
        for (int i = 0; i < values.length; i++) {
            if (Math.abs(values[i] - Prefs.getDefaultSpeed()) < 0.01f) checked = i;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Default playback speed")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Prefs.setDefaultSpeed(values[which]);
                    updateLabels();
                    dialog.dismiss();
                })
                .show();
    }

    private void showConcurrentDialog() {
        final int[] values = {1, 2, 3, 4};
        String[] labels = {"1 download", "2 downloads", "3 downloads", "4 downloads"};
        int checked = Math.max(0, Math.min(3, Prefs.getMaxConcurrentDownloads() - 1));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Simultaneous downloads")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Prefs.setMaxConcurrentDownloads(values[which]);
                    updateLabels();
                    dialog.dismiss();
                })
                .show();
    }

    private void showFolderDialog() {
        String[] options = {"Default (Movies / Vidora)", "Choose folder…"};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Download location")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        Prefs.setDownloadDir(null);
                        updateLabels();
                    } else {
                        folderPicker.launch(null);
                    }
                })
                .show();
    }

    private void showHomeDialog() {
        EditText input = new EditText(requireContext());
        input.setText(Prefs.getBrowserHome());
        input.setSelectAllOnFocus(true);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Browser home page")
                .setView(input)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (!value.isEmpty()) {
                        Prefs.setBrowserHome(value);
                        updateLabels();
                    }
                })
                .show();
    }

    private void confirmClearHistory() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear history?")
                .setMessage("Browsing history and playback progress stored on this device will be deleted.")
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (dialog, which) -> {
                    AppDatabase.run(() -> {
                        AppDatabase.get().browserHistory().clear();
                        AppDatabase.get().history().clear();
                    });
                    Toast.makeText(requireContext(), "History cleared", Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void confirmClearBrowser() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear browser data?")
                .setMessage("Cookies, cache and local site data will be removed. "
                        + "You may be signed out of websites.")
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (dialog, which) -> {
                    clearBrowserData();
                    Toast.makeText(requireContext(), "Browser data cleared",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void clearBrowserData() {
        // Cookies and site storage cannot be cleared through a WebView method,
        // so a throwaway WebView is used for cache, history and form data.
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
            WebStorage.getInstance().deleteAllData();
            WebView webView = new WebView(requireContext());
            webView.clearCache(true);
            webView.clearHistory();
            webView.clearFormData();
            webView.destroy();
        } catch (Exception ignored) {
        }
        AppDatabase.run(() -> AppDatabase.get().browserHistory().clear());
    }

    private void clearCache() {
        // Cache only: favorites, history and downloads are kept.
        try {
            File cacheDir = requireContext().getCacheDir();
            deleteRecursive(cacheDir, true);
            try {
                CookieManager.getInstance().flush();
            } catch (Exception ignored) {
            }
        } catch (Exception ignored) {
        }
        updateLabels();
        Toast.makeText(requireContext(), "Cache cleared", Toast.LENGTH_SHORT).show();
    }

    private void deleteRecursive(File file, boolean keepDownloadParts) {
        if (file == null || !file.exists()) return;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursive(child, keepDownloadParts);
            }
        }
        // Never remove the temporary file of a download that is still running.
        if (keepDownloadParts && file.getName().startsWith("dl_")
                && file.getName().endsWith(".part")) {
            return;
        }
        file.delete();
    }

    private long cacheSize() {
        try {
            long size = dirSize(requireContext().getCacheDir());
            return size;
        } catch (Exception e) {
            return 0;
        }
    }

    private long dirSize(File dir) {
        if (dir == null || !dir.exists()) return 0;
        if (dir.isFile()) return dir.length();
        long size = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) size += dirSize(file);
        }
        return size;
    }

    private void confirmClearDownloads() {
        // Removes the list only; the saved files on the device are not touched.
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Clear download history?")
                .setMessage("Finished and failed download records will be removed. "
                        + "Downloaded video files stay on your device.")
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.action_clear, (dialog, which) -> {
                    AppDatabase.run(() -> {
                        AppDatabase.get().downloads().clearCompleted();
                        AppDatabase.get().downloads().clearFailed();
                    });
                    Toast.makeText(requireContext(), "Download history cleared",
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void showAbout() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Vidora " + versionName())
                .setMessage("All-in-one video player, browser and downloader.\n\n"
                        + "• Local video and music library with folders and favorites\n"
                        + "• Media3 powered player with gestures and PiP\n"
                        + "• Built-in browser with video detection\n"
                        + "• Direct, HLS and DASH download support\n"
                        + "• No ads, no trackers, no account, no server\n\n"
                        + "Signed for this device: Vidora (self-signed, CN=Vidora).")
                .setPositiveButton(R.string.action_close, null)
                .show();
    }

    private void showLegal() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Legal & privacy")
                .setMessage("Vidora is intended for legitimate playback and authorized downloads.\n\n"
                        + "Only download content you own or have permission to download. "
                        + "Vidora does not bypass DRM, paywalls or access restrictions, and "
                        + "cannot download DRM-protected platforms.\n\n"
                        + "Your browsing history, playback progress and downloads stay on "
                        + "this device. No personal data is collected or uploaded.\n\n"
                        + "Safety: Vidora only saves video and audio files. Apps, scripts "
                        + "and web pages are blocked from the downloader.")
                .setPositiveButton(R.string.action_close, null)
                .show();
    }

    private void toast(String message) {
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }
}
