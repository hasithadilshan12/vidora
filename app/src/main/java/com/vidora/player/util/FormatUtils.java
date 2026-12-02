package com.vidora.player.util;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public final class FormatUtils {

    private FormatUtils() {
    }

    /** 0:07 for short clips, 1:02:03 for long ones. */
    public static String time(long ms) {
        if (ms < 0) ms = 0;
        long totalSeconds = ms / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    public static String bytes(long bytes) {
        // Human readable size: KB, MB, GB... using 1024 as the step.
        if (bytes <= 0) return "0 B";
        double value = bytes;
        String[] units = {"B", "KB", "MB", "GB", "TB"};
        int index = 0;
        while (value >= 1024 && index < units.length - 1) {
            value /= 1024;
            index++;
        }
        if (index == 0) {
            return String.format(Locale.US, "%d %s", (long) value, units[index]);
        }
        return String.format(Locale.US, "%.1f %s", value, units[index]);
    }

    public static String speed(long bytesPerSecond) {
        return bytes(bytesPerSecond) + "/s";
    }

    public static String eta(long remainingBytes, long speedBps) {
        if (speedBps <= 0 || remainingBytes <= 0) return "--";
        long seconds = remainingBytes / speedBps;
        if (seconds < 60) return seconds + "s";
        if (seconds < 3600) return (seconds / 60) + "m " + (seconds % 60) + "s";
        return (seconds / 3600) + "h " + ((seconds % 3600) / 60) + "m";
    }

    public static String date(long millis) {
        return new SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new Date(millis));
    }

    public static String dateTime(long millis) {
        return new SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(new Date(millis));
    }

    public static String ago(long millis) {
        // Short relative time: "just now", "5m ago", "3h ago", "2d ago", then a date.
        long diff = System.currentTimeMillis() - millis;
        if (diff < TimeUnit.MINUTES.toMillis(1)) return "just now";
        if (diff < TimeUnit.HOURS.toMillis(1)) return (diff / TimeUnit.MINUTES.toMillis(1)) + "m ago";
        if (diff < TimeUnit.DAYS.toMillis(1)) return (diff / TimeUnit.HOURS.toMillis(1)) + "h ago";
        if (diff < TimeUnit.DAYS.toMillis(7)) return (diff / TimeUnit.DAYS.toMillis(1)) + "d ago";
        return date(millis);
    }

    public static String stripExtension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) return name.substring(0, dot);
        return name;
    }

    public static String sanitizeFileName(String name) {
        if (name == null || name.trim().isEmpty()) return "video";
        String clean = name.replaceAll("[\\\\/:*?\"<>|\\r\\n]", " ").trim();
        if (clean.length() > 90) clean = clean.substring(0, 90).trim();
        return clean.isEmpty() ? "video" : clean;
    }
}
