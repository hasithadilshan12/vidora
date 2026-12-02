package com.vidora.player.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface HistoryDao {

    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAt DESC LIMIT 200")
    LiveData<List<PlaybackHistory>> observeRecent();

    @Query("SELECT * FROM playback_history WHERE uri = :uri LIMIT 1")
    PlaybackHistory find(String uri);

    @Query("SELECT * FROM playback_history WHERE uri = :uri LIMIT 1")
    LiveData<PlaybackHistory> observe(String uri);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(PlaybackHistory item);

    @Query("DELETE FROM playback_history WHERE uri = :uri")
    void delete(String uri);

    @Query("DELETE FROM playback_history")
    void clear();
}
