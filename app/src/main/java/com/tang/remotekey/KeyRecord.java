package com.tang.remotekey;

import android.view.KeyEvent;

public class KeyRecord {

    /** raw = 直接从 /dev/input 读到的原始事件；a11y = 无障碍服务拿到的按键；atvv = 蓝牙语音协议 */
    public String source = "raw";
    public String device = "";
    public int scan = -1;
    public int keyCode = -1;
    /** 0 = 按下, 1 = 抬起, 2 = 长按重复 */
    public int action = 0;
    public long time = 0;

    public String keyName() {
        if (keyCode >= 0) {
            String n = KeyEvent.keyCodeToString(keyCode);
            return n.startsWith("KEYCODE_") ? n.substring(8) : n;
        }
        return "未知键";
    }

    public String scanText() {
        return scan >= 0 ? "0x" + Integer.toHexString(scan).toUpperCase() : "—";
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();
        sb.append(scan >= 0 ? "scan " + scanText() : "无 scan");
        sb.append(" · key ").append(keyCode >= 0 ? keyName() + "(" + keyCode + ")" : "无");
        if (device != null && !device.isEmpty()) {
            sb.append(" · ").append(device);
        }
        return sb.toString();
    }
}
