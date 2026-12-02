package com.vidora.player.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "favorites")
public class Favorite {

    @PrimaryKey
    @NonNull
    public String uri = "";

    public String title = "";

    public long durationMs;

    public long addedAt;

    public Favorite() {
    }

    public Favorite(@NonNull String uri, String title, long durationMs) {
        this.uri = uri;
        this.title = title;
        this.durationMs = durationMs;
        this.addedAt = System.currentTimeMillis();
    }
}
