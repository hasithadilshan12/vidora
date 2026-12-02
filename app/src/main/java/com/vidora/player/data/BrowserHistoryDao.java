package com.vidora.player.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface BrowserHistoryDao {

    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 500")
    LiveData<List<BrowserHistory>> observeAll();

    @Insert
    long insert(BrowserHistory history);

    @Query("DELETE FROM browser_history")
    void clear();

    @Query("DELETE FROM browser_history WHERE id = :id")
    void delete(long id);

    @Query("SELECT * FROM browser_history WHERE url = :url ORDER BY visitedAt DESC LIMIT 1")
    BrowserHistory latestFor(String url);
}
