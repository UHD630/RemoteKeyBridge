package com.tang.remotekey;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {

    private static SharedPreferences sp;

    public static void init(Context c) {
        sp = c.getSharedPreferences("rkb_prefs", Context.MODE_PRIVATE);
    }

    /** 设备名过滤器，逗号分隔多个关键词，空字符串表示接收所有输入设备 */
    public static String deviceFilter() {
        return sp.getString("device_filter", "Remote,G9N9N");
    }

    public static void setDeviceFilter(String v) {
        sp.edit().putString("device_filter", v == null ? "" : v.trim()).apply();
    }

    public static int longPressMs() {
        return sp.getInt("long_ms", 550);
    }

    public static void setLongPressMs(int v) {
        sp.edit().putInt("long_ms", v).apply();
    }

    public static int doubleGapMs() {
        return sp.getInt("double_ms", 320);
    }

    public static void setDoubleGapMs(int v) {
        sp.edit().putInt("double_ms", v).apply();
    }

    public static boolean atvvEnabled() {
        return sp.getBoolean("atvv_enabled", false);
    }

    public static void setAtvvEnabled(boolean v) {
        sp.edit().putBoolean("atvv_enabled", v).apply();
    }

    public static String atvvMac() {
        return sp.getString("atvv_mac", "");
    }

    public static void setAtvvMac(String mac) {
        sp.edit().putString("atvv_mac", mac == null ? "" : mac).apply();
    }

    public static String atvvDeviceName() {
        return sp.getString("atvv_name", "");
    }

    public static void setAtvvDeviceName(String name) {
        sp.edit().putString("atvv_name", name == null ? "" : name).apply();
    }
}
