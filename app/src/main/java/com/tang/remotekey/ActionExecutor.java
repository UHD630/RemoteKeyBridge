package com.tang.remotekey;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;

public class ActionExecutor {

    private static ActionExecutor instance;

    private A11yKeyService a11y;

    public static synchronized ActionExecutor get() {
        if (instance == null) instance = new ActionExecutor();
        return instance;
    }

    public void attachA11y(A11yKeyService service) {
        a11y = service;
    }

    public void detachA11y(A11yKeyService service) {
        if (a11y == service) a11y = null;
    }

    public void run(Rule rule, KeyRecord record) {
        try {
            if (Rule.A_APP.equals(rule.actionType)) {
                launchApp(rule.actionArg);
            } else if (Rule.A_URL.equals(rule.actionType)) {
                openUrl(rule.actionArg);
            } else if (Rule.A_VOICE.equals(rule.actionType)) {
                voice();
            } else if (Rule.A_TEXT.equals(rule.actionType)) {
                pasteText(rule.actionArg);
            } else if (Rule.A_GLOBAL.equals(rule.actionType)) {
                globalAction(rule.actionArg);
            } else if (Rule.A_VOLUME.equals(rule.actionType)) {
                volume(rule.actionArg);
            }
        } catch (Exception e) {
            toast("动作执行失败：" + e.getClass().getSimpleName());
        }
    }

    private void launchApp(String pkg) {
        if (TextUtils.isEmpty(pkg)) {
            toast("没有设置应用包名");
            return;
        }
        Context c = App.ctx();
        Intent intent = c.getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent == null) {
            toast("找不到应用：" + pkg);
            return;
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        c.startActivity(intent);
    }

    private void openUrl(String url) {
        if (TextUtils.isEmpty(url)) {
            toast("没有设置网址");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            App.ctx().startActivity(intent);
        } catch (Exception e) {
            toast("没有能打开这个网址的应用");
        }
    }

    public void voice() {
        Context c = App.ctx();
        Intent intent = new Intent(Intent.ACTION_VOICE_COMMAND);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (intent.resolveActivity(c.getPackageManager()) != null) {
            try {
                c.startActivity(intent);
                return;
            } catch (Exception ignored) {
            }
        }
        Intent assist = new Intent(Intent.ACTION_ASSIST);
        assist.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (assist.resolveActivity(c.getPackageManager()) != null) {
            try {
                c.startActivity(assist);
                return;
            } catch (Exception ignored) {
            }
        }
        toast("这台设备没有可用的语音助手，可以改成打开某个应用或输入法语音键");
    }

    private void pasteText(final String text) {
        if (TextUtils.isEmpty(text)) return;
        final Context c = App.ctx();
        ClipboardManager cm = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("rkb", text));
        }
        if (a11y == null) {
            toast("已复制到剪贴板（需要开启无障碍才能自动填入）");
            return;
        }
        AccessibilityNodeInfo node = a11y.getFocusNode();
        if (node == null) {
            toast("已复制到剪贴板，当前没有输入框");
            return;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        if (!ok) {
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            toast("已尝试粘贴");
        }
    }

    private void globalAction(String arg) {
        if (a11y == null) {
            toast("系统动作需要先开启无障碍服务");
            return;
        }
        int action;
        switch (arg == null ? "" : arg) {
            case "home":
                action = AccessibilityService.GLOBAL_ACTION_HOME;
                break;
            case "recents":
                action = AccessibilityService.GLOBAL_ACTION_RECENTS;
                break;
            case "notifications":
                action = AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS;
                break;
            case "quicksettings":
                action = AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS;
                break;
            case "split":
                action = AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN;
                break;
            case "back":
            default:
                action = AccessibilityService.GLOBAL_ACTION_BACK;
                break;
        }
        a11y.performGlobalAction(action);
    }

    private void volume(String arg) {
        AudioManager am = (AudioManager) App.ctx().getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return;
        String a = arg == null ? "" : arg;
        if ("up".equals(a)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE,
                    AudioManager.FLAG_SHOW_UI);
        } else if ("down".equals(a)) {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER,
                    AudioManager.FLAG_SHOW_UI);
        } else {
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0);
        }
    }

    private void toast(final String msg) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(App.ctx(), msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
