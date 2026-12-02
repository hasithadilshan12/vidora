package com.vidora.player.data;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Database(
        entities = {
                PlaybackHistory.class,
                Favorite.class,
                DownloadTask.class,
                Bookmark.class,
                BrowserHistory.class
        },
        version = 1,
        exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    public abstract HistoryDao history();

    public abstract FavoriteDao favorites();

    public abstract DownloadDao downloads();

    public abstract BookmarkDao bookmarks();

    public abstract BrowserHistoryDao browserHistory();

    private static volatile AppDatabase instance;
    private static ExecutorService executor;

    public static void init(Context context) {
        if (instance == null) {
            synchronized (AppDatabase.class) {
                if (instance == null) {
                    instance = Room.databaseBuilder(context.getApplicationContext(),
                                    AppDatabase.class, "vidora.db")
                            .fallbackToDestructiveMigration()
                            .build();
                    executor = Executors.newFixedThreadPool(4);
                }
            }
        }
    }

    public static AppDatabase get() {
        return instance;
    }

    public static ExecutorService io() {
        return executor;
    }

    public static void run(Runnable runnable) {
        executor.execute(runnable);
    }
}
