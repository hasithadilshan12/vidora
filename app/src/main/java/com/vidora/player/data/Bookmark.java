package com.vidora.player.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "bookmarks")
public class Bookmark {

    @PrimaryKey(autoGenerate = true)
    public long id;

    public String title = "";

    @NonNull
    public String url = "";

    public long createdAt;

    public Bookmark() {
    }

    public Bookmark(String title, @NonNull String url) {
        this.title = title;
        this.url = url;
        this.createdAt = System.currentTimeMillis();
    }
}
