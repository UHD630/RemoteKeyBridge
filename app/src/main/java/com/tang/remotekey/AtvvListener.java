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
 * 语音键监听（Google Voice over BLE / ATVV v1.0）。
 *
 * 真正的服务 UUID 是 AB5E0001-5A21-4F05-BC7D-AF01F617B664，
 * 不是网上常传的 0xABF0/0xABF3（那个不是这套协议），以前探测不到就是查错了 UUID。
 *   AB5E0002 transmit  AB5E0003 audio  AB5E0004 control
 * 遥控器按下语音键时会在 control 上 notify 一条 0x0C（AUDIO_START），
 * 松手或再按一下发 0x00 / 0x08（AUDIO_STOP），所以不需要录任何音频就能识别按键。
 */
public class AtvvListener {

    private static final String TAG = "AtvvListener";

    public static final UUID SVC_ATVV = UUID.fromString("ab5e0001-5a21-4f05-bc7d-af01f617b664");
    public static final UUID CHR_TX = UUID.fromString("ab5e0002-5a21-4f05-bc7d-af01f617b664");
    public static final UUID CHR_AUDIO = UUID.fromString("ab5e0003-5a21-4f05-bc7d-af01f617b664");
    public static final UUID CHR_CONTROL = UUID.fromString("ab5e0004-5a21-4f05-bc7d-af01f617b664");
    public static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    public interface Callback {
        void onVoiceKeyDown();

        void onVoiceKeyUp();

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
                setState("已断开（status=" + status + "）");
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            try {
                BluetoothGattService svc = g.getService(SVC_ATVV);
                if (svc == null) {
                    StringBuilder sb = new StringBuilder("没有 AB5E0001 服务，实际有：");
                    int n = 0;
                    for (BluetoothGattService s : g.getServices()) {
                        if (n++ >= 6) break;
                        String u = s.getUuid().toString();
                        sb.append(u, 0, 8).append(" ");
                    }
                    if (n == 0) sb.append("（一个都没发现）");
                    setState(sb.toString());
                    return;
                }

                int enabled = 0;
                StringBuilder log = new StringBuilder();
                for (BluetoothGattCharacteristic ch : svc.getCharacteristics()) {
                    int props = ch.getProperties();
                    log.append(shortUuid(ch.getUuid())).append(":")
                            .append(Integer.toHexString(props)).append(" ");
                    boolean notifiable = (props & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                            || (props & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0;
                    if (notifiable) {
                        g.setCharacteristicNotification(ch, true);
                        BluetoothGattDescriptor d = ch.getDescriptor(CCCD);
                        if (d != null) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                            } else {
                                d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                                g.writeDescriptor(d);
                            }
                        }
                        enabled++;
                    }
                }
                Log.d(TAG, "service chars: " + log);
                setState(enabled > 0
                        ? "监听中（已订阅 " + enabled + " 个特征值）"
                        : "ATVV 服务在，但没有可订阅的特征值：" + log);
            } catch (Exception e) {
                setState("订阅失败：" + e.getClass().getSimpleName());
            }
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic chr) {
            handleControl(chr.getUuid(), chr.getValue());
        }
    };

    private static String shortUuid(UUID u) {
        String s = u.toString();
        return s.substring(4, 8);
    }

    private void handleControl(UUID uuid, byte[] data) {
        if (data == null || data.length == 0) return;
        if (!CHR_CONTROL.equals(uuid)) {
            // 只处理控制点，音频数据一大把，不要刷日志
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : data) sb.append(String.format("%02X ", b));
        Log.d(TAG, "control: " + sb);

        for (Callback c : callbacks) {
            try {
                c.onRawControl(data);
            } catch (Exception ignored) {
            }
        }

        int op = data[0] & 0xFF;
        boolean down = op == 0x0C || op == 0x01 || op == 0x0A;
        boolean up = op == 0x00 || op == 0x08 || op == 0x02 || op == 0x0B;
        if (down && !voiceDown) {
            voiceDown = true;
            setState("语音键按下");
            for (Callback c : callbacks) {
                try {
                    c.onVoiceKeyDown();
                } catch (Exception ignored) {
                }
            }
        } else if (up && voiceDown) {
            voiceDown = false;
            setState("监听中（语音键已松开）");
            for (Callback c : callbacks) {
                try {
                    c.onVoiceKeyUp();
                } catch (Exception ignored) {
                }
            }
        }
    }
}
