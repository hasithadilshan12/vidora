package com.vidora.player.download;

import android.net.Uri;

import java.util.Locale;

/**
 * Vidora is a media app, so it must never save executable or web payloads.
 * An app that can write .apk / .exe / .html files into shared storage is
 * exactly what security scanners call riskware, and it is a real danger to
 * the user as well. Every download entry point checks this guard.
 */
public final class DownloadGuard {

    private static final String[] BLOCKED_EXTENSIONS = {
            ".apk", ".apks", ".xapk", ".apkm", ".aab", ".dex", ".jar",
            ".exe", ".msi", ".msix", ".bat", ".cmd", ".com", ".scr", ".pif",
            ".vbs", ".vbe", ".js", ".jse", ".wsf", ".wsh", ".ps1", ".sh",
            ".html", ".htm", ".xhtml", ".svg", ".php", ".asp", ".jsp"
    };

    private static final String[] BLOCKED_MIME_PREFIXES = {
            "application/vnd.android.package-archive",
            "application/java-archive",
            "application/x-msdownload",
            "application/x-msi",
            "application/x-msdos-program",
            "application/x-executable",
            "application/x-sh",
            "application/x-shellscript",
            "text/html",
            "application/xhtml+xml",
            "image/svg+xml"
    };

    private DownloadGuard() {
    }

    /** True when the URL clearly points at something Vidora must not save. */
    public static boolean isBlockedUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        String path;
        try {
            path = Uri.parse(url).getPath();
        } catch (Exception e) {
            path = url;
        }
        if (path == null || path.isEmpty()) path = url;
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        String lower = path.toLowerCase(Locale.US).trim();
        for (String extension : BLOCKED_EXTENSIONS) {
            if (lower.endsWith(extension)) return true;
        }
        return false;
    }

    /** True when a server reports a type that is not playable media. */
    public static boolean isBlockedMime(String mime) {
        if (mime == null || mime.isEmpty()) return false;
        String lower = mime.toLowerCase(Locale.US).trim();
        int semicolon = lower.indexOf(';');
        if (semicolon >= 0) lower = lower.substring(0, semicolon).trim();
        for (String prefix : BLOCKED_MIME_PREFIXES) {
            if (lower.startsWith(prefix)) return true;
        }
        return false;
    }

    public static String message() {
        return "Vidora only downloads video and audio files. "
                + "Apps, scripts and web pages are blocked for your safety.";
    }
}
