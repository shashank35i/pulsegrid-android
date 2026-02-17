package com.pulsegrid.app;

import com.google.firebase.database.FirebaseDatabase;

public class MyApp extends android.app.Application {
    private static MyApp instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        // Must call before any DatabaseReference usage
        FirebaseDatabase.getInstance().setPersistenceEnabled(true);
    }

    public static MyApp getInstance() {
        return instance;
    }

    public static android.content.Context getAppContext() {
        return instance != null ? instance.getApplicationContext() : null;
    }
}

