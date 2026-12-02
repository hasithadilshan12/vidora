package com.vidora.player.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface BookmarkDao {

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    LiveData<List<Bookmark>> observeAll();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    long insert(Bookmark bookmark);

    @Query("DELETE FROM bookmarks WHERE id = :id")
    void delete(long id);

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    Bookmark findByUrl(String url);
}
