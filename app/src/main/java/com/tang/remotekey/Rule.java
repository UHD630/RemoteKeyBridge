package com.tang.remotekey;

import org.json.JSONException;
import org.json.JSONObject;

public class Rule {

    public static final int MATCH_SCAN = 0;
    public static final int MATCH_KEY = 1;

    public static final int PRESS_SINGLE = 0;
    public static final int PRESS_DOUBLE = 1;
    public static final int PRESS_LONG = 2;

    public static final String A_APP = "app";
    public static final String A_URL = "url";
    public static final String A_VOICE = "voice";
    public static final String A_TEXT = "text";
    public static final String A_GLOBAL = "global";
    public static final String A_VOLUME = "volume";

    public String id = "";
    public String label = "";
    public String deviceFilter = "";
    public int matchType = MATCH_SCAN;
    public int code = 0;
    public int press = PRESS_SINGLE;
    public String actionType = A_APP;
    public String actionArg = "";
    public boolean swallow = true;
    public boolean enabled = true;

    public static String pressName(int p) {
        switch (p) {
            case PRESS_DOUBLE:
                return "双击";
            case PRESS_LONG:
                return "长按";
            default:
                return "单击";
        }
    }

    public static String actionName(String type) {
        if (A_APP.equals(type)) return "打开应用";
        if (A_URL.equals(type)) return "打开网址";
        if (A_VOICE.equals(type)) return "语音输入";
        if (A_TEXT.equals(type)) return "粘贴文本";
        if (A_GLOBAL.equals(type)) return "系统动作";
        if (A_VOLUME.equals(type)) return "音量";
        return type;
    }

    public String describe() {
        String key = matchType == MATCH_SCAN
                ? "scan 0x" + Integer.toHexString(code).toUpperCase()
                : "key " + code;
        return key + " · " + pressName(press) + " → " + actionName(actionType)
                + (actionArg.isEmpty() ? "" : " (" + actionArg + ")");
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("label", label);
        o.put("deviceFilter", deviceFilter);
        o.put("matchType", matchType);
        o.put("code", code);
        o.put("press", press);
        o.put("actionType", actionType);
        o.put("actionArg", actionArg);
        o.put("swallow", swallow);
        o.put("enabled", enabled);
        return o;
    }

    public static Rule fromJson(JSONObject o) {
        Rule r = new Rule();
        r.id = o.optString("id", "");
        r.label = o.optString("label", "");
        r.deviceFilter = o.optString("deviceFilter", "");
        r.matchType = o.optInt("matchType", MATCH_SCAN);
        r.code = o.optInt("code", 0);
        r.press = o.optInt("press", PRESS_SINGLE);
        r.actionType = o.optString("actionType", A_APP);
        r.actionArg = o.optString("actionArg", "");
        r.swallow = o.optBoolean("swallow", true);
        r.enabled = o.optBoolean("enabled", true);
        return r;
    }

    public Rule copy() {
        Rule r = new Rule();
        r.id = id;
        r.label = label;
        r.deviceFilter = deviceFilter;
        r.matchType = matchType;
        r.code = code;
        r.press = press;
        r.actionType = actionType;
        r.actionArg = actionArg;
        r.swallow = swallow;
        r.enabled = enabled;
        return r;
    }
}
