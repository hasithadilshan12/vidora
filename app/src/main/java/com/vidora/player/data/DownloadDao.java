package com.vidora.player.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    LiveData<List<DownloadTask>> observeAll();

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    List<DownloadTask> getAll();

    @Query("SELECT * FROM downloads WHERE status = :status ORDER BY createdAt ASC")
    List<DownloadTask> byStatus(int status);

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    DownloadTask find(long id);

    @Query("SELECT * FROM downloads WHERE url = :url AND status != 4 LIMIT 1")
    DownloadTask findByUrl(String url);

    @Insert
    long insert(DownloadTask task);

    @androidx.room.Update
    void update(DownloadTask task);

    @Query("UPDATE downloads SET status = :status, error = :error, updatedAt = :now WHERE id = :id")
    void updateStatus(long id, int status, String error, long now);

    @Query("UPDATE downloads SET downloadedBytes = :bytes, totalBytes = :total, speedBps = :speed, status = 1, updatedAt = :now WHERE id = :id")
    void updateProgress(long id, long bytes, long total, long speed, long now);

    @Query("UPDATE downloads SET segmentIndex = :index, downloadedBytes = :bytes, updatedAt = :now WHERE id = :id")
    void updateSegment(long id, int index, long bytes, long now);

    @Query("DELETE FROM downloads WHERE id = :id")
    void delete(long id);

    @Query("DELETE FROM downloads WHERE status = 3")
    void clearCompleted();

    @Query("DELETE FROM downloads WHERE status = 4")
    void clearFailed();
}
