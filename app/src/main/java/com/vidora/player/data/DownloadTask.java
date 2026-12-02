package com.vidora.player.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * One download in the queue, stored in Room so it survives app restarts.
 * status/type use the constants below.
 */
@Entity(tableName = "downloads")
public class DownloadTask implements java.io.Serializable {

    public static final int STATUS_QUEUED = 0;
    public static final int STATUS_DOWNLOADING = 1;
    public static final int STATUS_PAUSED = 2;
    public static final int STATUS_COMPLETED = 3;
    public static final int STATUS_FAILED = 4;

    public static final String TYPE_DIRECT = "direct";
    public static final String TYPE_HLS = "hls";
    public static final String TYPE_DASH = "dash";

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String url = "";

    public String pageUrl = "";

    public String title = "";

    public String fileName = "";

    public String quality = "";

    public String mimeType = "video/mp4";

    public String type = TYPE_DIRECT;

    public int status = STATUS_QUEUED;

    public long downloadedBytes;

    public long totalBytes;

    public int segmentIndex;

    public String filePath = "";

    public String error = "";

    public long createdAt;

    public long updatedAt;

    public String thumbnailUrl = "";

    public long speedBps;

    public String referer = "";

    public String userAgent = "";
}
