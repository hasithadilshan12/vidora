package com.vidora.player.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface FavoriteDao {

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    LiveData<List<Favorite>> observeAll();

    @Query("SELECT * FROM favorites WHERE uri = :uri LIMIT 1")
    Favorite find(String uri);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(Favorite favorite);

    @Query("DELETE FROM favorites WHERE uri = :uri")
    void delete(String uri);

    @Query("DELETE FROM favorites")
    void clear();
}
