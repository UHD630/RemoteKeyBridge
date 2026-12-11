package com.tang.remotekey;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity
        implements RawKeyService.StatusListener, AtvvListener.Callback {

    private TextView tvA11y, tvOverlay, tvChannel, tvDevices, tvAtvv, btnFilter, btnAtvv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        tvA11y = findViewById(R.id.tvA11y);
        tvOverlay = findViewById(R.id.tvOverlay);
        tvChannel = findViewById(R.id.tvChannel);
        tvDevices = findViewById(R.id.tvDevices);
        tvAtvv = findViewById(R.id.tvAtvv);
        btnFilter = findViewById(R.id.btnFilter);
        btnAtvv = findViewById(R.id.btnAtvv);

        findViewById(R.id.btnA11y).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (Exception e) {
                    toast("打不开无障碍设置");
                }
            }
        });

        findViewById(R.id.btnOverlay).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Settings.canDrawOverlays(MainActivity.this)) {
                    toast("已经有悬浮窗权限了");
                    return;
                }
                try {
                    Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Exception e) {
                    toast("打不开权限设置");
                }
            }
        });

        findViewById(R.id.btnStart).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                askNotifPermission();
                RawKeyService.start(MainActivity.this);
                toast("监听已启动，接下来需要执行一次 ADB 命令");
                showCommandDialog();
            }
        });

        findViewById(R.id.btnCommand).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showCommandDialog();
            }
        });

        btnFilter.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFilterDialog();
            }
        });

        findViewById(R.id.btnLearn).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, LearnActivity.class));
            }
        });

        findViewById(R.id.btnRules).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, RulesActivity.class));
            }
        });

        findViewById(R.id.btnPickBt).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickBluetoothDevice();
            }
        });

        btnAtvv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleAtvv();
            }
        });

        RawKeyService.addStatusListener(this);
        AtvvListener.get().addCallback(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshStatus();
        if (Prefs.atvvEnabled()) {
            AtvvListener.get().start(this);
        }
    }

    @Override
    protected void onDestroy() {
        RawKeyService.removeStatusListener(this);
        AtvvListener.get().removeCallback(this);
        super.onDestroy();
    }

    private void refreshStatus() {
        boolean a11y = isA11yEnabled();
        tvA11y.setText(a11y ? "无障碍 ✓" : "无障碍 ✗");
        tvA11y.setTextColor(getResources().getColor(a11y ? R.color.ok : R.color.warn));

        boolean overlay = Settings.canDrawOverlays(this);
        tvOverlay.setText(overlay ? "悬浮窗 ✓" : "悬浮窗 ✗");
        tvOverlay.setTextColor(getResources().getColor(overlay ? R.color.ok : R.color.warn));

        if (RawKeyService.isRunning()) {
            List<String> devs = RawKeyService.connectedDevices();
            if (devs.isEmpty()) {
                tvChannel.setText("通道 等授权");
                tvChannel.setTextColor(getResources().getColor(R.color.warn));
            } else {
                tvChannel.setText("通道 ✓" + devs.size());
                tvChannel.setTextColor(getResources().getColor(R.color.ok));
            }
            StringBuilder sb = new StringBuilder();
            for (String d : devs) {
                sb.append("· ").append(d).append("\n");
            }
            if (sb.length() == 0) {
                List<String> inv = RawKeyService.readInventory(this);
                if (!inv.isEmpty()) {
                    sb.append("已启动，但还没收到事件。系统里的输入设备：\n");
                    int n = 0;
                    for (String line : inv) {
                        String[] p = line.split("\\|", 2);
                        String name = p.length > 1 ? p[1] : "";
                        if (name.isEmpty()) name = "(无名设备)";
                        sb.append("· ").append(name).append("\n");
                        if (++n >= 8) break;
                    }
                }
            }
            tvDevices.setText(sb.toString().trim());
        } else {
            tvChannel.setText("通道 ✗");
            tvChannel.setTextColor(getResources().getColor(R.color.sub));
            tvDevices.setText("还没启动。先处理上面的权限，再点启动。");
        }

        btnFilter.setText("设备名过滤：" + (Prefs.deviceFilter().isEmpty() ? "全部" : Prefs.deviceFilter()));

        boolean atvvOn = Prefs.atvvEnabled();
        String mac = Prefs.atvvMac();
        String name = Prefs.atvvDeviceName();
        tvAtvv.setText(atvvOn
                ? "状态：" + AtvvListener.get().state() + (mac.isEmpty() ? "" : "（" + (name.isEmpty() ? mac : name) + "）")
                : "未启用" + (mac.isEmpty() ? "" : "（已选 " + (name.isEmpty() ? mac : name) + "）"));
        btnAtvv.setText(atvvOn ? "关闭语音键监听" : "启用语音键");
    }

    private boolean isA11yEnabled() {
        if (A11yKeyService.isConnected()) return true;
        try {
            String enabled = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null) return false;
            String target = getPackageName() + "/" + A11yKeyService.class.getName();
            return enabled.contains(target);
        } catch (Exception e) {
            return false;
        }
    }

    private void askNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.POST_NOTIFICATIONS}, 11);
        }
    }

    private void showCommandDialog() {
        HelperInstaller.refreshScript(this);
        final String cmd = HelperInstaller.adbCommand(this);
        String msg = "在电脑上执行一次这条命令（平板开 USB 调试并连上电脑）：\n\n" + cmd
                + "\n\n路径用的是这台设备上的真实路径，整行复制即可，不要自己改。"
                + "它只负责把遥控器的原始按键事件写进本应用目录，应用这边读文件，所以不依赖 netcat，也不用每次重复执行。";
        new AlertDialog.Builder(this)
                .setTitle("ADB 授权命令")
                .setMessage(msg)
                .setPositiveButton("复制", (d, w) -> copy(cmd))
                .setNegativeButton("关闭", null)
                .show();
    }

    private void showFilterDialog() {
        final EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setText(Prefs.deviceFilter());
        et.setHint("逗号分隔关键词，例如 Remote,G9N9N；留空表示全部设备");
        new AlertDialog.Builder(this)
                .setTitle("设备名过滤")
                .setView(et)
                .setPositiveButton("保存", (d, w) -> {
                    Prefs.setDeviceFilter(et.getText().toString());
                    if (RawKeyService.isRunning()) {
                        RawKeyService.stop(this);
                        RawKeyService.start(this);
                    }
                    refreshStatus();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void toggleAtvv() {
        if (Prefs.atvvEnabled()) {
            Prefs.setAtvvEnabled(false);
            AtvvListener.get().stop();
            refreshStatus();
            return;
        }
        if (Prefs.atvvMac().isEmpty()) {
            pickBluetoothDevice();
            return;
        }
        if (!AtvvListener.hasPermission(this)) {
            if (Build.VERSION.SDK_INT >= 31) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 12);
            }
            return;
        }
        Prefs.setAtvvEnabled(true);
        AtvvListener.get().start(this);
        refreshStatus();
    }

    private void pickBluetoothDevice() {
        if (!AtvvListener.hasPermission(this)) {
            if (Build.VERSION.SDK_INT >= 31) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 12);
                toast("授权后再点一次");
            }
            return;
        }
        List<BluetoothDevice> devices = AtvvListener.bondedDevices(this);
        if (devices.isEmpty()) {
            toast("系统里还没有已配对的蓝牙设备，先去设置里把遥控器配对");
            return;
        }
        final List<String> labels = new ArrayList<>();
        for (BluetoothDevice d : devices) {
            String n;
            try {
                n = d.getName();
            } catch (Exception e) {
                n = null;
            }
            labels.add((n == null || n.isEmpty() ? "未知设备" : n) + "\n" + d.getAddress());
        }
        new AlertDialog.Builder(this)
                .setTitle("选择遥控器")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    BluetoothDevice dev = devices.get(which);
                    Prefs.setAtvvMac(dev.getAddress());
                    try {
                        Prefs.setAtvvDeviceName(dev.getName());
                    } catch (Exception ignored) {
                    }
                    toast("已选择，点「启用语音键」开始");
                    refreshStatus();
                })
                .show();
    }

    private void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("rkb", text));
        }
        toast("已复制");
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onStatusChanged() {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
            }
        });
    }

    @Override
    public void onVoiceKeyDown() {
        KeyEngine.get().fireVirtualVoice();
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                toast("语音键：已触发");
            }
        });
    }

    @Override
    public void onRawControl(final byte[] data) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                StringBuilder sb = new StringBuilder("ATVV: ");
                for (byte b : data) {
                    sb.append(String.format("%02X ", b));
                }
                tvAtvv.setText(tvAtvv.getText() + "  " + sb);
            }
        });
    }

    @Override
    public void onStateChanged(String state) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
            }
        });
    }
}
