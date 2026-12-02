package com.vidora.player;

import android.app.Application;

import com.vidora.player.data.AppDatabase;
import com.vidora.player.data.Prefs;

public class VidoraApp extends Application {

    private static VidoraApp instance;

    public static VidoraApp get() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        AppDatabase.init(this);
        Prefs.init(this);
    }
}
