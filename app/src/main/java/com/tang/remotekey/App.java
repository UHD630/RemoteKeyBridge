package com.tang.remotekey;

import android.app.Application;
import android.content.Context;

public class App extends Application {

    private static App instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Prefs.init(this);
        RuleStore.init(this);
    }

    public static Context ctx() {
        return instance.getApplicationContext();
    }

    public static App self() {
        return instance;
    }
}
