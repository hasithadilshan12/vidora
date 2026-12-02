package com.vidora.player.browser;

import android.content.Context;

import com.vidora.player.R;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

public final class VideoDetector {

    private static String cachedJs;

    private VideoDetector() {
    }

    /**
     * Injected into the page. Finds the single main player (the video the user is
     * actually watching), ignores muted autoplay ads, banner-shaped ad embeds and
     * tiny preview thumbnails, and reports only the best candidate through the
     * VidoraBridge interface.
     */
    public static synchronized String js(Context context) {
        if (cachedJs == null) {
            try (InputStream in = context.getResources()
                    .openRawResource(R.raw.video_detector)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
                cachedJs = out.toString("UTF-8");
            } catch (Exception e) {
                cachedJs = "";
            }
        }
        return cachedJs;
    }

    public static String typeFor(String url) {
        String lower = url.toLowerCase();
        if (lower.contains(".m3u8")) return "hls";
        if (lower.contains(".mpd")) return "dash";
        return "mp4";
    }
}
