package com.tang.remotekey;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;

public class HelperInstaller {

    public static final String INVENTORY = "rkb_devices.txt";
    public static final String STREAMS = "rkb_streams.txt";
    public static final String ERROR_FILE = "rkb_error.txt";
    public static final String SCRIPT = "rkb_start.sh";

    public static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        if (d != null) {
            // 目录默认只有本应用能进，shell 那边就写不进来了；放开成 777
            if (!d.exists()) d.mkdirs();
            d.setReadable(true, false);
            d.setWritable(true, false);
            d.setExecutable(true, false);
            return d;
        }
        return c.getFilesDir();
    }

    public static File scriptFile(Context c) {
        return new File(dir(c), SCRIPT);
    }

    /** 写一份最新的助手脚本；每次启动监听都会刷新，过滤词也一起写进去 */
    public static void refreshScript(Context c) {
        String script = buildScript(Prefs.deviceFilter());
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

    private static String buildScript(String filter) {
        String keywords = filter == null ? "" : filter.replace("\"", "").trim();
        StringBuilder sb = new StringBuilder();
        sb.append("#!/system/bin/sh\n");
        sb.append("# 遥控按键映射 · 事件转发助手\n");
        sb.append("# 以 shell 身份读取 /dev/input 原始事件，按设备写成增量文件，App 轮询读取。\n");
        sb.append("# 不依赖 nc，断线自动重来，App 重启后无需重新执行。\n");
        sb.append("DIR=$(dirname \"$0\")\n");
        sb.append("umask 000\n");
        sb.append("chmod 777 \"$DIR\" 2>/dev/null\n");
        sb.append("INV=\"$DIR/").append(INVENTORY).append("\"\n");
        sb.append("IDX=\"$DIR/").append(STREAMS).append("\"\n");
        sb.append("ERR=\"$DIR/").append(ERROR_FILE).append("\"\n");
        sb.append("KEYWORDS=\"").append(keywords).append("\"\n");
        sb.append("rm -f \"$ERR\" \"$IDX\"\n");
        sb.append("rm -f \"$DIR\"/d_event*.bin\n");
        sb.append("pkill -f rkbstream_ >/dev/null 2>&1\n");
        sb.append("sleep 1\n");
        sb.append(": > \"$INV\"\n");
        sb.append("chmod 666 \"$INV\" 2>/dev/null\n");
        sb.append("for d in /dev/input/event*; do\n");
        sb.append("  n=$(getevent -p \"$d\" 2>/dev/null | sed -n 's/^ *name: *\"\\(.*\\)\"/\\1/p' | head -n 1)\n");
        sb.append("  echo \"$d|$n\" >> \"$INV\"\n");
        sb.append("  ok=0\n");
        sb.append("  if [ -z \"$KEYWORDS\" ]; then ok=1; fi\n");
        sb.append("  ks=$(echo \"$KEYWORDS\" | tr ',' ' ')\n");
        sb.append("  for k in $ks; do\n");
        sb.append("    case \"$n\" in *\"$k\"*) ok=1 ;; esac\n");
        sb.append("  done\n");
        sb.append("  if [ \"$ok\" = \"1\" ]; then\n");
        sb.append("    b=$(basename \"$d\")\n");
        sb.append("    echo \"$b|$n|$DIR/d_$b.bin\" >> \"$IDX\"\n");
        sb.append("    sh -c 'd=\"$1\"; o=\"$2\"; while true; do cat \"$d\" >> \"$o\"; sleep 1; done' rkbstream_\"$b\" \"$d\" \"$DIR/d_$b.bin\" &\n");
        sb.append("    chmod 666 \"$IDX\" \"$DIR/d_$b.bin\" 2>/dev/null\n");
        sb.append("  fi\n");
        sb.append("done\n");
        sb.append("wait\n");
        return sb.toString();
    }
}
