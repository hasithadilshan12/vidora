package com.vidora.player.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(tableName = "playback_history", indices = {@Index(value = "uri", unique = true)})
public class PlaybackHistory {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String uri = "";

    public String title = "";

    public long positionMs;

    public long durationMs;

    public long lastPlayedAt;

    public PlaybackHistory() {
    }

    public PlaybackHistory(@NonNull String uri, String title, long positionMs, long durationMs) {
        this.uri = uri;
        this.title = title;
        this.positionMs = positionMs;
        this.durationMs = durationMs;
        this.lastPlayedAt = System.currentTimeMillis();
    }
}
