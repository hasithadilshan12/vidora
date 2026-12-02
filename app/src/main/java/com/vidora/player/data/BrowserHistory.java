package com.vidora.player.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "browser_history")
public class BrowserHistory {

    @PrimaryKey(autoGenerate = true)
    public long id;

    public String title = "";

    @NonNull
    public String url = "";

    public long visitedAt;

    public BrowserHistory() {
    }

    public BrowserHistory(String title, @NonNull String url) {
        this.title = title;
        this.url = url;
        this.visitedAt = System.currentTimeMillis();
    }
}
