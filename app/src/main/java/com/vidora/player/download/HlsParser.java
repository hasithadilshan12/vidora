package com.vidora.player.download;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minimal HLS (m3u8) playlist parser supporting master playlists,
 * media playlists, EXT-X-MAP init segments and AES-128 encryption.
 */
public final class HlsParser {

    public static class Variant {
        public String url;
        public long bandwidth;
        public int height;
        public String resolution = "";

        public String label() {
            if (height > 0) return height + "p";
            if (resolution != null && !resolution.isEmpty()) return resolution;
            return Math.round(bandwidth / 1000.0) + " kbps";
        }
    }

    public static class Segment {
        public String url;
        public double duration;
        public String keyUri;
        public String iv;
        public long sequence;
        public boolean encrypted;
    }

    public static class Playlist {
        public boolean master;
        public final List<Variant> variants = new ArrayList<>();
        public final List<Segment> segments = new ArrayList<>();
        public String initUrl;
        public double totalDuration;
        public boolean encrypted;
        public boolean unsupportedEncryption;
    }

    private HlsParser() {
    }

    public static Playlist parse(String content, String baseUrl) {
        Playlist playlist = new Playlist();
        if (content == null) return playlist;
        String[] lines = content.split("\\r?\\n");
        if (content.contains("#EXT-X-STREAM-INF")) {
            playlist.master = true;
            Variant pending = null;
            for (String raw : lines) {
                String line = raw.trim();
                if (line.startsWith("#EXT-X-STREAM-INF:")) {
                    pending = new Variant();
                    String attrs = line.substring("#EXT-X-STREAM-INF:".length());
                    for (String part : attrs.split(",")) {
                        String[] kv = part.split("=", 2);
                        if (kv.length != 2) continue;
                        String key = kv[0].trim().toUpperCase(Locale.US);
                        String value = kv[1].trim();
                        if (key.equals("BANDWIDTH")) {
                            try {
                                pending.bandwidth = Long.parseLong(value);
                            } catch (Exception ignored) {
                            }
                        } else if (key.equals("RESOLUTION")) {
                            pending.resolution = value;
                            try {
                                int x = value.toLowerCase(Locale.US).indexOf('x');
                                if (x > 0) pending.height = Integer.parseInt(value.substring(x + 1));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                } else if (!line.isEmpty() && !line.startsWith("#") && pending != null) {
                    pending.url = resolve(baseUrl, line);
                    playlist.variants.add(pending);
                    pending = null;
                }
            }
            return playlist;
        }

        String keyUri = null;
        String iv = null;
        boolean encrypted = false;
        long sequence = 0;
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXT-X-KEY:")) {
                String attrs = line.substring("#EXT-X-KEY:".length());
                String method = attr(attrs, "METHOD");
                if ("NONE".equalsIgnoreCase(method)) {
                    encrypted = false;
                    keyUri = null;
                    iv = null;
                } else if ("AES-128".equalsIgnoreCase(method)) {
                    encrypted = true;
                    keyUri = resolve(baseUrl, attr(attrs, "URI"));
                    iv = attr(attrs, "IV");
                } else {
                    playlist.unsupportedEncryption = true;
                }
            } else if (line.startsWith("#EXT-X-MAP:")) {
                String attrs = line.substring("#EXT-X-MAP:".length());
                String uri = attr(attrs, "URI");
                if (uri != null && !uri.isEmpty()) {
                    playlist.initUrl = resolve(baseUrl, uri);
                }
            } else if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                try {
                    sequence = Long.parseLong(line.substring("#EXT-X-MEDIA-SEQUENCE:".length()).trim());
                } catch (Exception ignored) {
                }
            } else if (line.startsWith("#EXTINF:")) {
                Segment segment = new Segment();
                try {
                    String value = line.substring("#EXTINF:".length());
                    int comma = value.indexOf(',');
                    if (comma > 0) value = value.substring(0, comma);
                    segment.duration = Double.parseDouble(value.trim());
                } catch (Exception ignored) {
                }
                segment.encrypted = encrypted;
                segment.keyUri = keyUri;
                segment.iv = iv;
                segment.sequence = sequence;
                playlist.segments.add(segment);
                playlist.totalDuration += segment.duration;
            } else if (!line.startsWith("#")) {
                if (!playlist.segments.isEmpty()) {
                    Segment last = playlist.segments.get(playlist.segments.size() - 1);
                    if (last.url == null) {
                        last.url = resolve(baseUrl, line);
                        sequence++;
                    }
                }
            }
        }
        playlist.encrypted = encrypted;
        return playlist;
    }

    private static String attr(String attrs, String key) {
        for (String part : attrs.split(",")) {
            String[] kv = part.split("=", 2);
            if (kv.length != 2) continue;
            if (kv[0].trim().equalsIgnoreCase(key)) {
                String value = kv[1].trim();
                if (value.startsWith("\"") && value.endsWith("\"") && value.length() > 1) {
                    value = value.substring(1, value.length() - 1);
                }
                return value;
            }
        }
        return "";
    }

    public static String resolve(String base, String relative) {
        if (relative == null) return null;
        if (relative.startsWith("http://") || relative.startsWith("https://")) return relative;
        try {
            URI baseUri = URI.create(base);
            return baseUri.resolve(relative).toString();
        } catch (Exception e) {
            try {
                int slash = base.lastIndexOf('/');
                if (slash > 0) return base.substring(0, slash + 1) + relative;
            } catch (Exception ignored) {
            }
            return relative;
        }
    }

    public static String pickVariant(Playlist playlist, int preferredHeight) {
        if (playlist.variants.isEmpty()) return null;
        Variant best = null;
        for (Variant variant : playlist.variants) {
            if (variant.url == null) continue;
            if (best == null) {
                best = variant;
                continue;
            }
            if (preferredHeight > 0) {
                int bestDiff = Math.abs(best.height - preferredHeight);
                int diff = Math.abs(variant.height - preferredHeight);
                if (diff < bestDiff) best = variant;
            } else if (variant.bandwidth > best.bandwidth) {
                best = variant;
            }
        }
        return best == null ? null : best.url;
    }

    public static JSONArray variantsToJson(Playlist playlist) {
        JSONArray array = new JSONArray();
        try {
            for (Variant variant : playlist.variants) {
                JSONObject object = new JSONObject();
                object.put("url", variant.url);
                object.put("height", variant.height);
                object.put("bandwidth", variant.bandwidth);
                object.put("label", variant.label());
                array.put(object);
            }
        } catch (Exception ignored) {
        }
        return array;
    }
}
