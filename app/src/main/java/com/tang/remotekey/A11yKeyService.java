package com.tang.remotekey;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

public class A11yKeyService extends AccessibilityService {

    private static A11yKeyService instance;

    public static A11yKeyService get() {
        return instance;
    }

    public static boolean isConnected() {
        return instance != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(info);
        }
        ActionExecutor.get().attachA11y(this);
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        KeyRecord r = new KeyRecord();
        r.source = "a11y";
        r.device = "a11y";
        r.scan = event.getScanCode();
        r.keyCode = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            r.action = event.getRepeatCount() > 0 ? 2 : 0;
        } else {
            r.action = 1;
        }
        r.time = event.getEventTime();
        KeyEngine.get().feed(r);
        return KeyEngine.get().shouldSwallow(r);
    }

    /** 当前获得输入焦点的可编辑节点 */
    public AccessibilityNodeInfo getFocusNode() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return null;
        AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focused != null && focused.isEditable()) return focused;
        AccessibilityNodeInfo editable = findEditable(root);
        return editable != null ? editable : focused;
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (node.isEditable()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            AccessibilityNodeInfo r = findEditable(child);
            if (r != null) return r;
        }
        return null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        ActionExecutor.get().detachA11y(this);
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        instance = null;
        ActionExecutor.get().detachA11y(this);
        super.onDestroy();
    }
}
