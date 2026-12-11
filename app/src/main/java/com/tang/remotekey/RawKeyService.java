package com.tang.remotekey;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 读取 shell 助手转出来的 /dev/input 原始事件。
 *
 * 为什么用文件而不是 socket：很多国产 ROM 的 toybox 把 nc 精简掉了，脚本连不上端口就整个退出了。
 * 现在助手脚本把每个匹配到的输入设备直接 cat 到自己目录下的 d_eventN.bin，这里轮询增量读取。
 * 代价是十几毫秒的延迟，换来的是不依赖任何网络工具。
 */
public class RawKeyService extends Service {

    private static final String TAG = "RKB";
    private static final String CHANNEL_ID = "rkb_listen";
    private static final int NOTIFY_ID = 4101;
    private static final int POLL_MS = 12;
    private static final long MAX_FILE = 1024 * 1024;

    public interface StatusListener {
        void onStatusChanged();
    }

    private static volatile boolean running = false;
    private static final Set<String> deviceNames = new LinkedHashSet<>();
    private static final List<StatusListener> statusListeners = new CopyOnWriteArrayList<>();

    private Thread pollThread;
    private final List<Stream> streams = new ArrayList<>();
    private long indexStamp = -1;

    private int structSize = 24;
    private int typeOff = 16;
    private int codeOff = 18;
    private int valueOff = 20;

    static class Stream {
        String name = "";
        String dev = "";
        File file;
        RandomAccessFile raf;
        long offset;
        byte[] carry = new byte[0];
        int lastScan = -1;
    }

    public static boolean isRunning() {
        return running;
    }

    public static List<String> connectedDevices() {
        synchronized (deviceNames) {
            return new ArrayList<>(deviceNames);
        }
    }

    public static void addStatusListener(StatusListener l) {
        if (l != null && !statusListeners.contains(l)) statusListeners.add(l);
    }

    public static void removeStatusListener(StatusListener l) {
        statusListeners.remove(l);
    }

    private static void notifyStatus() {
        for (StatusListener l : statusListeners) {
            try {
                l.onStatusChanged();
            } catch (Exception ignored) {
            }
        }
    }

    public static void start(Context c) {
        Intent i = new Intent(c, RawKeyService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.startForegroundService(i);
        } else {
            c.startService(i);
        }
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, RawKeyService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        if (Build.SUPPORTED_64_BIT_ABIS.length > 0) {
            structSize = 24;
        } else {
            structSize = 16;
        }
        typeOff = structSize - 8;
        codeOff = structSize - 6;
        valueOff = structSize - 4;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && nm.getNotificationChannel(CHANNEL_ID) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "遥控器监听",
                        NotificationManager.IMPORTANCE_MIN);
                ch.setDescription("保持按键监听在后台运行");
                nm.createNotificationChannel(ch);
            }
        }
    }

    private Notification buildNotification() {
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle("遥控按键映射")
                .setContentText("正在监听遥控器按键")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(NOTIFY_ID, buildNotification());
        HelperInstaller.refreshScript(this);
        startPolling();
        return START_STICKY;
    }

    private void startPolling() {
        if (running) return;
        running = true;
        pollThread = new Thread(new Runnable() {
            @Override
            public void run() {
                pollLoop();
            }
        }, "rkb-poll");
        pollThread.setDaemon(true);
        pollThread.start();
        notifyStatus();
    }

    private void pollLoop() {
        while (running) {
            try {
                File idx = new File(HelperInstaller.dir(this), HelperInstaller.STREAMS);
                long stamp = idx.exists() ? (idx.lastModified() * 31 + idx.length()) : -1;
                if (stamp != indexStamp) {
                    indexStamp = stamp;
                    reloadIndex(idx);
                }
                boolean live = false;
                for (Stream s : streams) {
                    if (s.file != null && s.file.exists()) live = true;
                    pollStream(s);
                }
                KeyEngine.get().rawChannelOnline = live;
                Thread.sleep(POLL_MS);
            } catch (InterruptedException e) {
                break;
            } catch (Throwable t) {
                try {
                    Thread.sleep(80);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }
    }

    private void reloadIndex(File idx) {
        List<Stream> next = new ArrayList<>();
        try {
            if (idx.exists()) {
                FileInputStream fis = new FileInputStream(idx);
                byte[] buf = new byte[(int) idx.length()];
                int n = fis.read(buf);
                fis.close();
                if (n > 0) {
                    String text = new String(buf, 0, n, "UTF-8");
                    for (String line : text.split("\n")) {
                        String[] p = line.trim().split("\\|", 3);
                        if (p.length < 3) continue;
                        Stream s = new Stream();
                        s.dev = p[0];
                        s.name = p[1];
                        s.file = new File(p[2]);
                        next.add(s);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        for (Stream old : streams) closeQuietly(old);
        streams.clear();
        streams.addAll(next);
        synchronized (deviceNames) {
            deviceNames.clear();
            for (Stream s : streams) deviceNames.add(s.name.isEmpty() ? s.dev : s.name);
        }
        Log.d(TAG, "streams=" + streams.size());
        notifyStatus();
    }

    private void pollStream(Stream s) {
        if (s.file == null || !s.file.exists()) return;
        try {
            long len = s.file.length();
            if (s.offset > len) {
                s.offset = 0;
                s.carry = new byte[0];
            }
            if (len == s.offset) return;
            if (s.raf == null) s.raf = new RandomAccessFile(s.file, "r");
            s.raf.seek(s.offset);
            int want = (int) Math.min(8192, len - s.offset);
            byte[] buf = new byte[want];
            int n = s.raf.read(buf, 0, want);
            if (n <= 0) return;
            s.offset += n;
            handleBytes(s, buf, n);
            if (len > MAX_FILE) {
                s.raf.setLength(0);
                s.offset = 0;
                s.carry = new byte[0];
            }
        } catch (Exception e) {
            closeQuietly(s);
            s.offset = 0;
        }
    }

    private void handleBytes(Stream s, byte[] buf, int n) {
        int total = s.carry.length + n;
        byte[] all = new byte[total];
        System.arraycopy(s.carry, 0, all, 0, s.carry.length);
        System.arraycopy(buf, 0, all, s.carry.length, n);

        int count = total / structSize;
        for (int i = 0; i < count; i++) {
            int base = i * structSize;
            int type = u16(all, base + typeOff);
            int code = u16(all, base + codeOff);
            int value = s32(all, base + valueOff);
            if (type == 4 && code == 4) {
                s.lastScan = value;
            } else if (type == 1) {
                KeyRecord r = new KeyRecord();
                r.source = "raw";
                r.device = s.name;
                r.scan = s.lastScan;
                r.action = value == 0 ? 1 : (value == 1 ? 0 : 2);
                r.time = System.currentTimeMillis();
                Log.d(TAG, "raw key dev=" + s.name + " scan=0x"
                        + Integer.toHexString(s.lastScan) + " value=" + value);
                KeyEngine.get().feed(r);
            }
        }
        s.carry = Arrays.copyOfRange(all, count * structSize, total);
    }

    private static void closeQuietly(Stream s) {
        try {
            if (s.raf != null) s.raf.close();
        } catch (Exception ignored) {
        }
        s.raf = null;
    }

    private static int u16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static int s32(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    @Override
    public void onDestroy() {
        running = false;
        KeyEngine.get().rawChannelOnline = false;
        for (Stream s : streams) closeQuietly(s);
        streams.clear();
        synchronized (deviceNames) {
            deviceNames.clear();
        }
        notifyStatus();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /** 读取助手写下的输入设备清单（用于界面展示排障） */
    public static List<String> readInventory(Context c) {
        List<String> out = new ArrayList<>();
        try {
            File f = new File(HelperInstaller.dir(c), HelperInstaller.INVENTORY);
            if (!f.exists()) return out;
            FileInputStream fis = new FileInputStream(f);
            byte[] buf = new byte[(int) f.length()];
            int n = fis.read(buf);
            fis.close();
            if (n <= 0) return out;
            String text = new String(buf, 0, n, "UTF-8");
            for (String line : text.split("\n")) {
                if (!line.trim().isEmpty()) out.add(line.trim());
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
