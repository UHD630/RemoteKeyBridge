package com.tang.remotekey;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;

public class HelperInstaller {

    public static final String INVENTORY = "rkb_devices.txt";
    public static final String ERROR_FILE = "rkb_error.txt";
    public static final String SCRIPT = "rkb_start.sh";

    public static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null ? d : c.getFilesDir();
    }

    public static File scriptFile(Context c) {
        return new File(dir(c), SCRIPT);
    }

    /** 写一份最新的助手脚本；每次启动监听都会刷新 */
    public static void refreshScript(Context c) {
        String script = buildScript();
        try {
            File f = scriptFile(c);
            FileOutputStream fos = new FileOutputStream(f, false);
            fos.write(script.getBytes("UTF-8"));
            fos.flush();
            fos.close();
            f.setReadable(true, false);
            f.setExecutable(true, false);
        } catch (Exception ignored) {
        }
    }

    public static String scriptSdcardPath(Context c) {
        File f = scriptFile(c);
        String p = f.getAbsolutePath();
        int idx = p.indexOf("/Android/data/");
        if (idx > 0) {
            return "/sdcard" + p.substring(idx);
        }
        return p;
    }

    public static String adbCommand(Context c) {
        return "adb shell \"nohup sh " + scriptSdcardPath(c) + " >/dev/null 2>&1 &\"";
    }

    private static String buildScript() {
        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# 遥控按键映射 · 事件转发助手\n");
        sb.append("# 作用：用 shell 身份读取 /dev/input 原始事件，通过本机端口转发给 App。\n");
        sb.append("# 断线会自动重连，App 重启后无需重新执行。\n");
        sb.append("PORT=47823\n");
        sb.append("DIR=$(dirname \"$0\")\n");
        sb.append("INV=\"$DIR/").append(INVENTORY).append("\"\n");
        sb.append("ERR=\"$DIR/").append(ERROR_FILE).append("\"\n");
        sb.append("rm -f \"$ERR\"\n");
        sb.append("if ! command -v nc >/dev/null 2>&1; then\n");
        sb.append("  echo NC_MISSING > \"$ERR\"\n");
        sb.append("  exit 1\n");
        sb.append("fi\n");
        sb.append("pkill -f \"127.0.0.1 $PORT\" >/dev/null 2>&1\n");
        sb.append("sleep 1\n");
        sb.append(": > \"$INV\"\n");
        sb.append("for d in /dev/input/event*; do\n");
        sb.append("  n=$(getevent -i \"$d\" 2>/dev/null | sed -n 's/^ *name: *\"\\(.*\\)\"/\\1/p' | head -n 1)\n");
        sb.append("  echo \"$d|$n\" >> \"$INV\"\n");
        sb.append("done\n");
        sb.append("for d in /dev/input/event*; do\n");
        sb.append("  n=$(getevent -i \"$d\" 2>/dev/null | sed -n 's/^ *name: *\"\\(.*\\)\"/\\1/p' | head -n 1)\n");
        sb.append("  ( while true; do\n");
        sb.append("      { echo \"DEVICE|$d|$n\"; cat \"$d\"; } | nc 127.0.0.1 $PORT\n");
        sb.append("      sleep 1\n");
        sb.append("    done ) &\n");
        sb.append("done\n");
        sb.append("wait\n");
        return sb.toString();
    }
}
