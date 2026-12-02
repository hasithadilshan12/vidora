package com.vidora.player.library;

import com.vidora.player.util.FormatUtils;

/**
 * One video or song in the library. MediaStore rows and files from the app
 * folder are converted into this simple object so the UI does not depend on
 * cursors or Room.
 */
public class LocalVideo {

    public long id;
    public String uri = "";
    public String name = "";
    public long duration;
    public long size;
    public long dateAdded;
    public String folder = "";
    public String path = "";
    public int width;
    public int height;
    public boolean audio;
    public String artist = "";

    public String title() {
        // File name without ".mp4"/".mkv" etc.
        return FormatUtils.stripExtension(name);
    }

    public String qualityLabel() {
        // Small badge like 720p/1080p/4K. Songs have no resolution.
        if (audio) return "";
        if (height >= 2160) return "4K";
        if (height >= 1440) return "2K";
        if (height >= 1080) return "1080p";
        if (height >= 720) return "720p";
        if (height >= 480) return "480p";
        if (height > 0) return height + "p";
        return "";
    }
}
