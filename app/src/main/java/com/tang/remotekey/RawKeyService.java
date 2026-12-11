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

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 监听本机 47823 端口，接收 shell 助手转发过来的 /dev/input 原始事件。
 * 只有原始通道才能看到"HID 用法码"，从而区分 YouTube / Netflix 这种被系统映射成同一个按键的键。
 */
public class RawKeyService extends Service {

    public static final int PORT = 47823;
    private static final String CHANNEL_ID = "rkb_listen";
    private static final int NOTIFY_ID = 4101;

    public interface StatusListener {
        void onStatusChanged();
    }

    private static volatile boolean running = false;
    private static final Set<String> deviceNames = new LinkedHashSet<>();
    private static final List<StatusListener> statusListeners = new CopyOnWriteArrayList<>();

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private final List<Socket> clients = new CopyOnWriteArrayList<>();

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
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                        ? PendingIntent.FLAG_IMMUTABLE : 0);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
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
        startServer();
        return START_STICKY;
    }

    private void startServer() {
        if (running) return;
        try {
            serverSocket = new ServerSocket(PORT, 32, InetAddress.getByName("127.0.0.1"));
            running = true;
            acceptThread = new Thread(new Runnable() {
                @Override
                public void run() {
                    while (running) {
                        try {
                            final Socket s = serverSocket.accept();
                            Thread t = new Thread(new Runnable() {
                                @Override
                                public void run() {
                                    handleClient(s);
                                }
                            });
                            t.setDaemon(true);
                            t.start();
                        } catch (Exception e) {
                            if (!running) break;
                        }
                    }
                }
            }, "rkb-accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        } catch (Exception e) {
            running = false;
        }
        KeyEngine.get().rawChannelOnline = running;
        notifyStatus();
    }

    private void handleClient(Socket socket) {
        String name = "";
        try {
            socket.setTcpNoDelay(true);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            String header = readLine(in, 1024);
            if (header == null) {
                closeQuietly(socket);
                return;
            }
            String[] parts = header.split("\\|", 3);
            if (parts.length < 2 || !"DEVICE".equals(parts[0])) {
                closeQuietly(socket);
                return;
            }
            String path = parts[1];
            name = parts.length > 2 ? parts[2] : "";
            String filter = Prefs.deviceFilter();
            if (filter != null && !filter.trim().isEmpty()
                    && !name.toLowerCase().contains(filter.trim().toLowerCase())) {
                closeQuietly(socket);
                return;
            }
            clients.add(socket);
            synchronized (deviceNames) {
                deviceNames.add(name.isEmpty() ? path : name);
            }
            KeyEngine.get().rawChannelOnline = true;
            notifyStatus();

            int structSize = Build.SUPPORTED_64_BIT_ABIS.length > 0 ? 24 : 16;
            int typeOff = structSize - 8;
            int codeOff = structSize - 6;
            int valueOff = structSize - 4;

            byte[] buf = new byte[structSize];
            int lastScan = -1;
            while (running) {
                if (!readFully(in, buf, structSize)) break;
                int type = u16(buf, typeOff);
                int code = u16(buf, codeOff);
                int value = s32(buf, valueOff);
                if (type == 4 && code == 4) {
                    lastScan = value;               // EV_MSC / MSC_SCAN：HID 用法码
                } else if (type == 1) {             // EV_KEY
                    KeyRecord r = new KeyRecord();
                    r.source = "raw";
                    r.device = name;
                    r.scan = lastScan;
                    r.action = value == 0 ? 1 : (value == 1 ? 0 : 2);
                    r.time = System.currentTimeMillis();
                    KeyEngine.get().feed(r);
                }
            }
        } catch (Exception ignored) {
        } finally {
            clients.remove(socket);
            closeQuietly(socket);
            if (!name.isEmpty()) {
                boolean stillOpen = false;
                for (Socket s : clients) {
                    if (!s.isClosed()) stillOpen = true;
                }
                if (!stillOpen) {
                    synchronized (deviceNames) {
                        deviceNames.clear();
                    }
                }
            }
            notifyStatus();
        }
    }

    private static boolean readFully(InputStream in, byte[] buf, int len) throws IOException {
        int off = 0;
        while (off < len) {
            int n = in.read(buf, off, len - off);
            if (n < 0) return false;
            off += n;
        }
        return true;
    }

    private static String readLine(InputStream in, int max) throws IOException {
        StringBuilder sb = new StringBuilder();
        while (sb.length() < max) {
            int c = in.read();
            if (c < 0) return sb.length() == 0 ? null : sb.toString();
            if (c == '\n') break;
            if (c != '\r') sb.append((char) c);
        }
        return sb.toString();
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

    private static void closeQuietly(Socket s) {
        try {
            if (s != null) s.close();
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        KeyEngine.get().rawChannelOnline = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (Exception ignored) {
        }
        for (Socket s : clients) closeQuietly(s);
        clients.clear();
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
