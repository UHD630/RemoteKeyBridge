package com.tang.remotekey;

import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;

public class App extends Application {

    private static App instance;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Prefs.init(this);
        RuleStore.init(this);
        askIgnoreBattery();
    }

    /**
     * 华为这类系统会把后台进程冻住，延迟判定就跑不完，表现就是“切到后台按键没反应”。
     * 这里申请一次电池优化白名单，系统会弹一个允许后台运行的对话框。
     */
    private void askIgnoreBattery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm == null || pm.isIgnoringBatteryOptimizations(getPackageName())) return;
            SharedPreferences sp = getSharedPreferences("rkb_prefs", MODE_PRIVATE);
            if (sp.getBoolean("battery_asked", false)) return;
            sp.edit().putBoolean("battery_asked", true).apply();
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    public static Context ctx() {
        return instance.getApplicationContext();
    }

    public static App self() {
        return instance;
    }
}