package com.tang.remotekey;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 语音键监听（ATVV）。
 * Google TV 遥控器的麦克风键，如果系统层面没有映射成按键，就只能从蓝牙语音协议里看到：
 * 按下时遥控器会在 ATVV 控制点发 MIC_OPEN，松开发 MIC_CLOSE。
 */
public class AtvvListener {

    private static final String TAG = "AtvvListener";

    public static final UUID SVC_ATVV = UUID.fromString("0000abf0-0000-1000-8000-00805f9b34fb");
    public static final UUID CHR_CONTROL = UUID.fromString("0000abf3-0000-1000-8000-00805f9b34fb");
    public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    public interface Callback {
        void onVoiceKeyDown();

        void onRawControl(byte[] data);

        void onStateChanged(String state);
    }

    private static AtvvListener instance;

    public static synchronized AtvvListener get() {
        if (instance == null) instance = new AtvvListener();
        return instance;
    }

    private final List<Callback> callbacks = new CopyOnWriteArrayList<>();
    private BluetoothGatt gatt;
    private String state = "未启动";
    private boolean voiceDown = false;

    public void addCallback(Callback c) {
        if (c != null && !callbacks.contains(c)) callbacks.add(c);
    }

    public void removeCallback(Callback c) {
        callbacks.remove(c);
    }

    public String state() {
        return state;
    }

    private void setState(String s) {
        state = s;
        for (Callback c : callbacks) {
            try {
                c.onStateChanged(s);
            } catch (Exception ignored) {
            }
        }
    }

    public static boolean hasPermission(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static List<BluetoothDevice> bondedDevices(Context c) {
        List<BluetoothDevice> out = new ArrayList<>();
        try {
            BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
            if (ad == null) return out;
            Set<BluetoothDevice> bonded = ad.getBondedDevices();
            if (bonded != null) out.addAll(bonded);
        } catch (Exception ignored) {
        }
        return out;
    }

    public void start(Context c) {
        if (!hasPermission(c)) {
            setState("缺少蓝牙权限");
            return;
        }
        String mac = Prefs.atvvMac();
        if (mac.isEmpty()) {
            setState("还没有选择遥控器");
            return;
        }
        stop();
        try {
            BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
            if (ad == null) {
                setState("这台设备没有蓝牙");
                return;
            }
            BluetoothDevice dev = ad.getRemoteDevice(mac);
            setState("正在连接 " + safeName(dev));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                gatt = dev.connectGatt(c, false, gattCallback, BluetoothDevice.TRANSPORT_LE);
            } else {
                gatt = dev.connectGatt(c, false, gattCallback);
            }
        } catch (Exception e) {
            setState("连接失败：" + e.getClass().getSimpleName());
        }
    }

    public void stop() {
        try {
            if (gatt != null) {
                gatt.disconnect();
                gatt.close();
            }
        } catch (Exception ignored) {
        }
        gatt = null;
        setState("已停止");
    }

    private String safeName(BluetoothDevice d) {
        try {
            String n = d.getName();
            return n == null ? d.getAddress() : n;
        } catch (Exception e) {
            return d.getAddress();
        }
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                setState("已连接，正在发现服务");
                try {
                    g.discoverServices();
                } catch (Exception ignored) {
                }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                setState("已断开");
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            try {
                BluetoothGattService svc = g.getService(SVC_ATVV);
                if (svc == null) {
                    // 把真实看到的服务列出来，方便判断是没这服务还是被系统挡了
                    StringBuilder sb = new StringBuilder("没有 ATVV 服务，实际有：");
                    int n = 0;
                    for (BluetoothGattService s : g.getServices()) {
                        if (n++ > 5) break;
                        String u = s.getUuid().toString();
                        sb.append(u.substring(4, 8)).append(" ");
                    }
                    if (n == 0) sb.append("（一个都没发现）");
                    setState(sb.toString());
                    return;
                }
                BluetoothGattCharacteristic chr = svc.getCharacteristic(CHR_CONTROL);
                if (chr == null) {
                    setState("没有找到语音控制特征值");
                    return;
                }
                g.setCharacteristicNotification(chr, true);
                BluetoothGattDescriptor d = chr.getDescriptor(CCCD);
                if (d != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    } else {
                        d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        g.writeDescriptor(d);
                    }
                }
                setState("监听中");
            } catch (Exception e) {
                setState("订阅失败：" + e.getClass().getSimpleName());
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic chr) {
            byte[] data = chr.getValue();
            handleControl(data);
        }
    };

    private void handleControl(byte[] data) {
        if (data == null || data.length == 0) return;
        for (Callback c : callbacks) {
            try {
                c.onRawControl(data);
            } catch (Exception ignored) {
            }
        }
        int op = data[0] & 0xFF;
        Log.d(TAG, "atvv control op=0x" + Integer.toHexString(op));
        if (op == 0x01 || op == 0x0A) {
            if (!voiceDown) {
                voiceDown = true;
                for (Callback c : callbacks) {
                    try {
                        c.onVoiceKeyDown();
                    } catch (Exception ignored) {
                    }
                }
            }
        } else if (op == 0x02 || op == 0x0B) {
            voiceDown = false;
        }
    }
}
