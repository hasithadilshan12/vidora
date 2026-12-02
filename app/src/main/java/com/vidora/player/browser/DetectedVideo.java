package com.vidora.player.browser;

import java.io.Serializable;

public class DetectedVideo implements Serializable {

    public String url = "";
    public String title = "";
    public String pageUrl = "";
    public String type = "mp4";
    public String quality = "";
    public String poster = "";
    public String referer = "";
    public String userAgent = "";
    public String mimeType = "";
    public int score = 0;

    public DetectedVideo() {
    }

    public DetectedVideo(String url, String title, String pageUrl, String type) {
        this.url = url;
        this.title = title;
        this.pageUrl = pageUrl;
        this.type = type;
    }

    public String typeLabel() {
        switch (type) {
            case "hls":
                return "HLS stream";
            case "dash":
                return "DASH stream";
            default:
                return "Video file";
        }
    }

    public String meta() {
        String label = typeLabel();
        if (quality != null && !quality.isEmpty()) {
            label += " · " + quality;
        }
        return label;
    }
}
