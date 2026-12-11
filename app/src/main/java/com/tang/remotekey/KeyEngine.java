package com.tang.remotekey;

import android.content.Context;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 按键 -> 规则 的匹配与执行。
 *
 * 定时器跑在独立的 HandlerThread 上，不用主线程 Looper，
 * 这样应用退到后台被系统冻结 UI 时，双击判定窗口也不会跟着卡死。
 */
class KeyEngine {

    private static final String TAG = "RKB";
    /** 双击判定窗口：按下后多久内再按算双击 */
    private static final long DOUBLE_WINDOW = 320;

    private static final KeyEngine INSTANCE = new KeyEngine();

    static KeyEngine get() {
        return INSTANCE;
    }

    private final Handler handler;
    private final List<KeyRecord> pendingSingles = new CopyOnWriteArrayList<>();
    private final List<String> log = new CopyOnWriteArrayList<>();
    private App app;

    private KeyEngine() {
        HandlerThread t = new HandlerThread("rkb-engine");
        t.start();
        handler = new Handler(t.getLooper());
    }

    void init(App app) {
        this.app = app;
    }

    synchronized void onKey(int code, String scan, String source, boolean down) {
        if (app == null) return;
        RuleStore store = app.store();
        for (KeyRecord k : store.keys()) {
            if (!k.code.equals(String.valueOf(code))) continue;
            if (k.scan != null && scan != null && !k.scan.isEmpty() && !k.scan.equals(scan)) continue;

            List<Rule> rules = store.rulesFor(k.id);
            if (rules.isEmpty()) continue;

            if (down) {
                for (Rule r : rules) {
                    if (Rule.TRIGGER_LONG.equals(r.trigger)) {
                        scheduleLong(k, r);
                    }
                }
            } else {
                for (Rule r : rules) {
                    if (Rule.TRIGGER_LONG.equals(r.trigger)) {
                        cancelLong(k);
                    }
                }
                boolean hasDouble = hasDoubleRule(k);
                if (hasDouble) {
                    if (pendingSingles.contains(k)) {
                        pendingSingles.remove(k);
                        handler.removeCallbacksAndMessages(k);
                        fire(k, Rule.TRIGGER_DOUBLE, scan, source);
                    } else {
                        pendingSingles.add(k);
                        handler.postDelayed(() -> {
                            if (pendingSingles.remove(k)) {
                                fire(k, Rule.TRIGGER_SINGLE, scan, source);
                            }
                        }, k, DOUBLE_WINDOW);
                    }
                } else {
                    // 没配双击就直接发，不用等 320ms
                    fire(k, Rule.TRIGGER_SINGLE, scan, source);
                }
            }
            return;
        }
        Log.d(TAG, "no rule code=" + code + " scan=" + scan + " down=" + down);
    }

    private boolean hasDoubleRule(KeyRecord k) {
        if (app == null) return false;
        for (Rule r : app.store().rulesFor(k.id)) {
            if (Rule.TRIGGER_DOUBLE.equals(r.trigger)) return true;
        }
        return false;
    }

    private void scheduleLong(KeyRecord k, Rule r) {
        handler.postDelayed(() -> fire(k, Rule.TRIGGER_LONG, null, null), k, 550);
    }

    private void cancelLong(KeyRecord k) {
        handler.removeCallbacksAndMessages(k);
    }

    private void fire(KeyRecord k, String trigger, String scan, String source) {
        if (app == null) return;
        for (Rule r : app.store().rulesFor(k.id)) {
            if (!r.trigger.equals(trigger)) continue;
            if (Rule.TRIGGER_DOUBLE.equals(trigger) && !Rule.TRIGGER_DOUBLE.equals(r.trigger)) continue;
            addLog(k.name + " · " + trigger + " → " + r.summary());
            Log.d(TAG, "fire key=" + k.name + " trigger=" + trigger + " action=" + r.type);
            ActionExecutor.run(app, r);
        }
    }

    private void addLog(String s) {
        log.add(0, s);
        while (log.size() > 50) log.remove(log.size() - 1);
    }

    List<String> log() {
        return log;
    }

    void clearLog() {
        log.clear();
    }

    void clearPending() {
        handler.removeCallbacksAndMessages(null);
        pendingSingles.clear();
    }
}
