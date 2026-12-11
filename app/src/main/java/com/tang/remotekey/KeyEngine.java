package com.tang.remotekey;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按键事件的中枢：负责收集三种来源的按键、做单击/双击/长按判定，再交给 ActionExecutor。
 */
public class KeyEngine {

    public interface Listener {
        void onKey(KeyRecord record);
    }

    private static KeyEngine instance;

    public static synchronized KeyEngine get() {
        if (instance == null) instance = new KeyEngine();
        return instance;
    }

    private final Handler handler = startWorker();
    private final Map<String, PressState> states = new HashMap<>();
    private final List<Listener> listeners = new ArrayList<>();

    /** 原始事件通道是否在线；在线时无障碍通道只负责“吃掉按键”，不再触发动作，避免重复触发 */
    public volatile boolean rawChannelOnline = false;

    /** 单击 / 长按的延迟判定放在自己的线程上，不跟界面共用主线程 */
    private static Handler startWorker() {
        HandlerThread t = new HandlerThread("rkb-engine");
        t.start();
        return new Handler(t.getLooper());
    }

    private static class PressState {
        long downAt;
        long lastUpAt = -1;
        int count = 0;
        boolean longFired;
        Runnable longTask;
        Runnable singleTask;
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void feed(final KeyRecord r) {
        for (Listener l : new ArrayList<>(listeners)) {
            try {
                l.onKey(r);
            } catch (Exception ignored) {
            }
        }

        boolean fromA11y = "a11y".equals(r.source);
        if (fromA11y && rawChannelOnline) return;
        if ("atvv".equals(r.source)) return;
        if (r.action == 2) return;

        final String key = r.device + "|" + (r.scan >= 0 ? "s" + r.scan : "k" + r.keyCode);
        PressState st = states.get(key);
        if (st == null) {
            st = new PressState();
            states.put(key, st);
        }
        final long now = SystemClock.uptimeMillis();

        if (r.action == 0) {
            boolean asDouble = st.lastUpAt > 0 && (now - st.lastUpAt) <= Prefs.doubleGapMs();
            if (asDouble) {
                if (st.singleTask != null) {
                    handler.removeCallbacks(st.singleTask);
                    st.singleTask = null;
                }
                st.count = 2;
            } else {
                st.count = 1;
            }
            st.downAt = now;
            st.longFired = false;
            if (st.longTask != null) handler.removeCallbacks(st.longTask);

            final PressState fs = st;
            st.longTask = new Runnable() {
                @Override
                public void run() {
                    if (fs.downAt == now) {
                        fs.longFired = true;
                        fire(r, Rule.PRESS_LONG);
                    }
                }
            };
            handler.postDelayed(st.longTask, Prefs.longPressMs());

        } else if (r.action == 1) {
            if (st.longTask != null) {
                handler.removeCallbacks(st.longTask);
                st.longTask = null;
            }
            if (st.longFired) {
                st.longFired = false;
                st.lastUpAt = -1;
                st.count = 0;
                return;
            }
            if (st.count == 2) {
                st.lastUpAt = -1;
                st.count = 0;
                fire(r, Rule.PRESS_DOUBLE);
            } else {
                final PressState fs = st;
                st.singleTask = new Runnable() {
                    @Override
                    public void run() {
                        fs.lastUpAt = -1;
                        fs.count = 0;
                        fire(r, Rule.PRESS_SINGLE);
                    }
                };
                handler.postDelayed(st.singleTask, Prefs.doubleGapMs());
            }
        }
    }

    /** 语音键（ATVV 通道）直接触发一次单击动作 */
    public void fireVirtualVoice() {
        KeyRecord r = new KeyRecord();
        r.source = "atvv";
        r.device = "voice";
        r.scan = -1;
        r.keyCode = -1;
        r.action = 0;
        r.time = System.currentTimeMillis();
        for (Listener l : new ArrayList<>(listeners)) {
            try {
                l.onKey(r);
            } catch (Exception ignored) {
            }
        }
        for (Rule rule : RuleStore.get().all()) {
            if (!rule.enabled) continue;
            if (Rule.A_VOICE.equals(rule.actionType)) {
                ActionExecutor.get().run(rule, r);
                return;
            }
        }
        ActionExecutor.get().voice();
    }

    private void fire(KeyRecord r, int press) {
        for (Rule rule : RuleStore.get().all()) {
            if (!rule.enabled || rule.press != press) continue;
            if (!deviceMatches(rule, r)) continue;
            if (rule.matchType == Rule.MATCH_SCAN) {
                if (r.scan != rule.code) continue;
            } else {
                if (r.keyCode != rule.code) continue;
            }
            ActionExecutor.get().run(rule, r);
            return;
        }
    }

    private boolean deviceMatches(Rule rule, KeyRecord r) {
        String f = rule.deviceFilter;
        if (f == null || f.trim().isEmpty()) return true;
        String dev = r.device == null ? "" : r.device;
        return dev.toLowerCase().contains(f.trim().toLowerCase());
    }

    /** 无障碍服务用：判断这个按键是否应该被拦截（避免系统再触发一次原生行为） */
    public boolean shouldSwallow(KeyRecord r) {
        for (Rule rule : RuleStore.get().all()) {
            if (!rule.enabled || !rule.swallow) continue;
            if (!deviceMatches(rule, r)) continue;
            if (rule.matchType == Rule.MATCH_SCAN) {
                if (r.scan >= 0 && r.scan == rule.code) return true;
                if (r.scan < 0) continue;
            } else {
                if (r.keyCode == rule.code) return true;
            }
        }
        return false;
    }
}
