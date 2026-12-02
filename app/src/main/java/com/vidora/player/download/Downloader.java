package com.vidora.player.download;

import android.util.Xml;

import com.vidora.player.data.DownloadTask;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Downloads direct media files, HLS streams and basic DASH streams
 * without any external server. All processing happens on the device.
 */
public final class Downloader {

    public interface Listener {
        void onProgress(long downloaded, long total, int segmentIndex);

        boolean isCancelled();
    }

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build();

    private Downloader() {
    }

    public static void download(DownloadTask task, File temp, Listener listener) throws Exception {
        if (DownloadGuard.isBlockedUrl(task.url)) {
            throw new IOException(DownloadGuard.message());
        }
        if (DownloadTask.TYPE_HLS.equals(task.type)) {
            downloadHls(task, temp, listener);
        } else if (DownloadTask.TYPE_DASH.equals(task.type)) {
            downloadDash(task, temp, listener);
        } else {
            downloadDirect(task, temp, listener);
        }
    }

    private static Request.Builder request(DownloadTask task, String url) {
        Request.Builder builder = new Request.Builder().url(url)
                .header("User-Agent", task.userAgent != null && !task.userAgent.isEmpty()
                        ? task.userAgent : "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36");
        if (task.referer != null && !task.referer.isEmpty()) {
            builder.header("Referer", task.referer);
        }
        return builder;
    }

    private static String getText(DownloadTask task, String url) throws IOException {
        try (Response response = CLIENT.newCall(request(task, url).build()).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code() + " while loading playlist");
            }
            ResponseBody body = response.body();
            return body == null ? "" : body.string();
        }
    }

    private static byte[] getBytes(DownloadTask task, String url) throws IOException {
        try (Response response = CLIENT.newCall(request(task, url).build()).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code());
            }
            ResponseBody body = response.body();
            return body == null ? new byte[0] : body.bytes();
        }
    }

    private static void downloadDirect(DownloadTask task, File temp, Listener listener)
            throws Exception {
        long existing = temp.exists() ? temp.length() : 0;
        Request.Builder builder = request(task, task.url);
        if (existing > 0) {
            builder.header("Range", "bytes=" + existing + "-");
        }
        try (Response response = CLIENT.newCall(builder.build()).execute()) {
            if (!response.isSuccessful() && response.code() != 416) {
                throw new IOException("HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) throw new IOException("Empty response");

            // 416 means the server says our byte range is already satisfied;
            // do not truncate a complete temporary file.
            if (response.code() == 416) {
                return;
            }

            // A server can lie about the file type, so never store an
            // executable or web payload even when the URL looked harmless.
            if (DownloadGuard.isBlockedMime(response.header("Content-Type"))) {
                throw new IOException(DownloadGuard.message());
            }

            boolean resumed = response.code() == 206;
            long total = body.contentLength() > 0
                    ? (resumed ? existing + body.contentLength() : body.contentLength())
                    : 0;

            FileOutputStream out = new FileOutputStream(temp, resumed);
            try (InputStream in = body.byteStream()) {
                byte[] buffer = new byte[64 * 1024];
                long downloaded = resumed ? existing : 0;
                long lastUpdate = System.currentTimeMillis();
                long lastBytes = downloaded;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (listener.isCancelled()) {
                        throw new CancelledException();
                    }
                    out.write(buffer, 0, read);
                    downloaded += read;
                    long now = System.currentTimeMillis();
                    if (now - lastUpdate > 400) {
                        listener.onProgress(downloaded, total, task.segmentIndex);
                        lastUpdate = now;
                        lastBytes = downloaded;
                    }
                }
                listener.onProgress(downloaded, total, task.segmentIndex);
            } finally {
                out.close();
            }
        }
    }

    private static void downloadHls(DownloadTask task, File temp, Listener listener)
            throws Exception {
        String playlistUrl = task.url;
        String content = getText(task, playlistUrl);
        HlsParser.Playlist playlist = HlsParser.parse(content, playlistUrl);

        if (playlist.master) {
            int preferred = parseQuality(task.quality);
            String variantUrl = HlsParser.pickVariant(playlist, preferred);
            if (variantUrl == null) throw new IOException("No playable stream found");
            playlistUrl = variantUrl;
            content = getText(task, playlistUrl);
            playlist = HlsParser.parse(content, playlistUrl);
        }

        if (playlist.segments.isEmpty()) {
            throw new IOException("No video segments found in playlist");
        }
        if (playlist.unsupportedEncryption) {
            throw new IOException("This stream uses sample-level encryption and cannot be downloaded");
        }

        FileOutputStream out = new FileOutputStream(temp, true);
        try {
            if (task.segmentIndex == 0 && playlist.initUrl != null) {
                byte[] init = getBytes(task, playlist.initUrl);
                out.write(init);
            }
            byte[] key = null;
            String keyUrl = null;

            for (int i = task.segmentIndex; i < playlist.segments.size(); i++) {
                if (listener.isCancelled()) {
                    throw new CancelledException();
                }
                HlsParser.Segment segment = playlist.segments.get(i);
                byte[] data = getBytes(task, segment.url);
                if (segment.encrypted && segment.keyUri != null) {
                    if (key == null || !segment.keyUri.equals(keyUrl)) {
                        key = getBytes(task, segment.keyUri);
                        keyUrl = segment.keyUri;
                    }
                    data = decrypt(data, key, segment.iv, segment.sequence);
                }
                out.write(data);
                out.flush();
                long size = temp.length();
                listener.onProgress(size, 0, i + 1);
                task.segmentIndex = i + 1;
            }
        } finally {
            out.close();
        }
    }

    private static byte[] decrypt(byte[] data, byte[] key, String ivHex, long sequence)
            throws Exception {
        byte[] iv = new byte[16];
        if (ivHex != null && ivHex.length() >= 34) {
            String clean = ivHex.startsWith("0x") ? ivHex.substring(2) : ivHex;
            for (int i = 0; i < 16 && (i * 2 + 1) < clean.length(); i++) {
                iv[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
            }
        } else {
            long seq = sequence;
            for (int i = 15; i >= 0; i--) {
                iv[i] = (byte) (seq & 0xFF);
                seq >>= 8;
            }
        }
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher.doFinal(data);
    }

    private static int parseQuality(String quality) {
        if (quality == null) return 0;
        String digits = quality.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return 0;
        try {
            return Integer.parseInt(digits);
        } catch (Exception e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // Basic DASH support (single period, SegmentTemplate / SegmentList)
    // ------------------------------------------------------------------

    private static void downloadDash(DownloadTask task, File temp, Listener listener)
            throws Exception {
        String mpd = getText(task, task.url);
        DashInfo info = parseDash(mpd, task.url, parseQuality(task.quality));
        if (info.segments.isEmpty()) {
            throw new IOException("Unsupported DASH manifest (no segment template found)");
        }

        FileOutputStream out = new FileOutputStream(temp, true);
        try {
            if (task.segmentIndex == 0 && info.initUrl != null) {
                out.write(getBytes(task, info.initUrl));
            }
            for (int i = task.segmentIndex; i < info.segments.size(); i++) {
                if (listener.isCancelled()) throw new CancelledException();
                out.write(getBytes(task, info.segments.get(i)));
                out.flush();
                listener.onProgress(temp.length(), 0, i + 1);
                task.segmentIndex = i + 1;
            }
        } finally {
            out.close();
        }
    }

    private static class DashInfo {
        String initUrl;
        final List<String> segments = new ArrayList<>();
    }

    private static DashInfo parseDash(String mpd, String baseUrl, int preferredHeight)
            throws Exception {
        DashInfo info = new DashInfo();
        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new StringReader(mpd));

        double mediaDuration = 0;
        double periodDuration = 0;
        int timescale = 1;
        int startNumber = 1;
        double segDuration = 0;
        String mediaTemplate = null;
        String initTemplate = null;
        String representationId = "";
        int bestHeight = -1;
        int currentAdaptationHeight = -1;
        boolean videoAdaptation = false;
        String chosenMedia = null;
        String chosenInit = null;
        List<String> segmentListUrls = null;
        String segmentListInit = null;

        int event = parser.getEventType();
        while (event != XmlPullParser.END_DOCUMENT) {
            String name = parser.getName();
            if (event == XmlPullParser.START_TAG) {
                if ("MPD".equals(name)) {
                    mediaDuration = parseIsoDuration(parser.getAttributeValue(null,
                            "mediaPresentationDuration"));
                } else if ("Period".equals(name)) {
                    periodDuration = parseIsoDuration(parser.getAttributeValue(null, "duration"));
                } else if ("AdaptationSet".equals(name)) {
                    String mime = parser.getAttributeValue(null, "mimeType");
                    String contentType = parser.getAttributeValue(null, "contentType");
                    videoAdaptation = "video".equals(contentType)
                            || (mime != null && mime.startsWith("video"));
                    currentAdaptationHeight = -1;
                    mediaTemplate = null;
                    initTemplate = null;
                    segmentListUrls = null;
                } else if ("SegmentTemplate".equals(name)) {
                    String media = parser.getAttributeValue(null, "media");
                    String init = parser.getAttributeValue(null, "initialization");
                    if (media != null) mediaTemplate = media;
                    if (init != null) initTemplate = init;
                    String dur = parser.getAttributeValue(null, "duration");
                    if (dur != null) {
                        try {
                            segDuration = Double.parseDouble(dur);
                        } catch (Exception ignored) {
                        }
                    }
                    String scale = parser.getAttributeValue(null, "timescale");
                    if (scale != null) {
                        try {
                            timescale = Integer.parseInt(scale);
                        } catch (Exception ignored) {
                        }
                    }
                    String start = parser.getAttributeValue(null, "startNumber");
                    if (start != null) {
                        try {
                            startNumber = Integer.parseInt(start);
                        } catch (Exception ignored) {
                        }
                    }
                } else if ("Representation".equals(name)) {
                    String id = parser.getAttributeValue(null, "id");
                    String heightAttr = parser.getAttributeValue(null, "height");
                    int height = heightAttr != null ? Integer.parseInt(heightAttr) : 0;
                    if (videoAdaptation && height > bestHeight) {
                        bestHeight = height;
                        representationId = id == null ? "" : id;
                        chosenMedia = mediaTemplate;
                        chosenInit = initTemplate;
                        segmentListUrls = segmentListUrls == null ? null : new ArrayList<>(segmentListUrls);
                    }
                } else if ("SegmentList".equals(name)) {
                    // handled below with child Initialization / SegmentURL
                } else if ("Initialization".equals(name)) {
                    String source = parser.getAttributeValue(null, "sourceURL");
                    if (source != null) segmentListInit = source;
                } else if ("SegmentURL".equals(name)) {
                    String media = parser.getAttributeValue(null, "media");
                    if (media != null) {
                        if (segmentListUrls == null) segmentListUrls = new ArrayList<>();
                        segmentListUrls.add(media);
                    }
                } else if ("BaseURL".equals(name)) {
                    String base = parser.nextText();
                    if (base != null && !base.trim().isEmpty()) {
                        baseUrl = HlsParser.resolve(baseUrl, base.trim());
                    }
                }
            }
            event = parser.next();
        }

        double duration = periodDuration > 0 ? periodDuration : mediaDuration;
        if (chosenMedia != null && duration > 0 && segDuration > 0) {
            int count = (int) Math.ceil(duration / (segDuration / timescale));
            String media = chosenMedia.replace("$RepresentationID$", representationId);
            if (chosenInit != null) {
                info.initUrl = HlsParser.resolve(baseUrl,
                        chosenInit.replace("$RepresentationID$", representationId));
            }
            for (int i = 0; i < count; i++) {
                String url = media.replace("$Number$", String.valueOf(startNumber + i))
                        .replace("$RepresentationID$", representationId);
                info.segments.add(HlsParser.resolve(baseUrl, url));
            }
        } else if (segmentListUrls != null && !segmentListUrls.isEmpty()) {
            if (segmentListInit != null && !segmentListInit.isEmpty()) {
                info.initUrl = HlsParser.resolve(baseUrl, segmentListInit);
            }
            for (String url : segmentListUrls) {
                info.segments.add(HlsParser.resolve(baseUrl, url));
            }
        }
        return info;
    }

    private static double parseIsoDuration(String value) {
        if (value == null || !value.startsWith("PT")) return 0;
        try {
            double seconds = 0;
            StringBuilder number = new StringBuilder();
            for (int i = 2; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isDigit(c) || c == '.') {
                    number.append(c);
                } else {
                    if (number.length() == 0) continue;
                    double amount = Double.parseDouble(number.toString());
                    number.setLength(0);
                    if (c == 'H') seconds += amount * 3600;
                    else if (c == 'M') seconds += amount * 60;
                    else if (c == 'S') seconds += amount;
                }
            }
            return seconds;
        } catch (Exception e) {
            return 0;
        }
    }

    public static class CancelledException extends IOException {
        CancelledException() {
            super("Cancelled");
        }
    }

    public static String suggestExtension(DownloadTask task) {
        if (DownloadTask.TYPE_HLS.equals(task.type)) {
            return ".ts";
        }
        String url = task.url == null ? "" : task.url.toLowerCase(Locale.US);
        int query = url.indexOf('?');
        if (query > 0) url = url.substring(0, query);
        if (url.endsWith(".mp4") || url.endsWith(".m4v")) return ".mp4";
        if (url.endsWith(".webm")) return ".webm";
        if (url.endsWith(".mkv")) return ".mkv";
        if (url.endsWith(".mov")) return ".mov";
        if (url.endsWith(".ts")) return ".ts";
        if (url.endsWith(".m3u8")) return ".ts";
        return ".mp4";
    }
}
