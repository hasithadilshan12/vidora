package com.vidora.player.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * All app settings live in one SharedPreferences file. Every getter has a safe
 * default, so the app works the first time it is opened.
 */
public class Prefs {

    public static final int THEME_SYSTEM = 0;
    public static final int THEME_LIGHT = 1;
    public static final int THEME_DARK = 2;

    private static SharedPreferences sp;

    public static void init(Context context) {
        if (sp == null) {
            sp = context.getApplicationContext()
                    .getSharedPreferences("vidora_prefs", Context.MODE_PRIVATE);
        }
        applyTheme();
    }

    private static SharedPreferences p() {
        return sp;
    }

    public static int getThemeMode() {
        return p().getInt("theme_mode", THEME_SYSTEM);
    }

    public static void setThemeMode(int mode) {
        p().edit().putInt("theme_mode", mode).apply();
        AppCompatDelegate.setDefaultNightMode(toNightMode(mode));
    }

    public static void applyTheme() {
        AppCompatDelegate.setDefaultNightMode(toNightMode(getThemeMode()));
    }

    private static int toNightMode(int mode) {
        // Map our simple theme setting to AppCompat's night mode value.
        if (mode == THEME_LIGHT) return AppCompatDelegate.MODE_NIGHT_NO;
        if (mode == THEME_DARK) return AppCompatDelegate.MODE_NIGHT_YES;
        return AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
    }

    public static float getDefaultSpeed() {
        return p().getFloat("default_speed", 1f);
    }

    public static void setDefaultSpeed(float speed) {
        p().edit().putFloat("default_speed", speed).apply();
    }

    public static boolean isResumePlayback() {
        return p().getBoolean("resume_playback", true);
    }

    public static void setResumePlayback(boolean value) {
        p().edit().putBoolean("resume_playback", value).apply();
    }

    public static boolean isBackgroundAudio() {
        return p().getBoolean("background_audio", true);
    }

    public static void setBackgroundAudio(boolean value) {
        p().edit().putBoolean("background_audio", value).apply();
    }

    public static boolean isWifiOnly() {
        return p().getBoolean("wifi_only", false);
    }

    public static void setWifiOnly(boolean value) {
        p().edit().putBoolean("wifi_only", value).apply();
    }

    public static int getMaxConcurrentDownloads() {
        return p().getInt("max_concurrent", 2);
    }

    public static void setMaxConcurrentDownloads(int value) {
        p().edit().putInt("max_concurrent", value).apply();
    }

    public static String getDownloadDir() {
        return p().getString("download_dir", null);
    }

    public static void setDownloadDir(String uri) {
        p().edit().putString("download_dir", uri).apply();
    }

    public static boolean isDownloadNotifications() {
        return p().getBoolean("download_notifications", true);
    }

    public static void setDownloadNotifications(boolean value) {
        p().edit().putBoolean("download_notifications", value).apply();
    }

    public static boolean isBrowserDesktopMode() {
        return p().getBoolean("browser_desktop", false);
    }

    public static void setBrowserDesktopMode(boolean value) {
        p().edit().putBoolean("browser_desktop", value).apply();
    }

    public static String getSearchEngine() {
        return p().getString("search_engine", "https://www.google.com/search?q=");
    }

    public static void setSearchEngine(String base) {
        p().edit().putString("search_engine", base).apply();
    }

    public static String getBrowserHome() {
        return p().getString("browser_home", "https://www.google.com");
    }

    public static void setBrowserHome(String url) {
        p().edit().putString("browser_home", url).apply();
    }

    public static boolean isSeenIntro() {
        return p().getBoolean("seen_intro", false);
    }

    public static void setSeenIntro(boolean value) {
        p().edit().putBoolean("seen_intro", value).apply();
    }

    public static boolean isLibraryListMode() {
        return p().getBoolean("library_list_mode", false);
    }

    public static void setLibraryListMode(boolean value) {
        p().edit().putBoolean("library_list_mode", value).apply();
    }

    public static int getSortMode() {
        return p().getInt("library_sort", 0);
    }

    public static void setSortMode(int value) {
        p().edit().putInt("library_sort", value).apply();
    }

    public static int getFolderSortMode() {
        return p().getInt("folder_sort", 0);
    }

    public static void setFolderSortMode(int value) {
        p().edit().putInt("folder_sort", value).apply();
    }

    public static int getLastTab() {
        return p().getInt("library_tab", 0);
    }

    public static void setLastTab(int value) {
        p().edit().putInt("library_tab", value).apply();
    }
}
