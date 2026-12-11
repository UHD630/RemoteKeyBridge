package com.tang.remotekey;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class RuleEditActivity extends AppCompatActivity {

    private Rule rule;
    private boolean isNew;

    private EditText etCode, etArg;
    private TextView tvKey, btnMatchType, btnPress, btnAction, btnDelete;
    private TextView btnPickApp, btnGlobalPick, btnVolumePick;
    private CheckBox cbSwallow;

    private static final String[] ACTIONS = {
            Rule.A_APP, Rule.A_URL, Rule.A_GLOBAL, Rule.A_VOLUME, Rule.A_VOICE, Rule.A_TEXT
    };

    private static final String[] GLOBAL_LABELS = {"返回", "桌面", "多任务", "通知栏", "快捷设置", "分屏"};
    private static final String[] GLOBAL_VALUES = {"back", "home", "recents", "notifications", "quicksettings", "split"};
    private static final String[] VOLUME_LABELS = {"音量 +", "音量 -", "静音切换"};
    private static final String[] VOLUME_VALUES = {"up", "down", "mute"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rule_edit);

        etCode = findViewById(R.id.etCode);
        etArg = findViewById(R.id.etArg);
        tvKey = findViewById(R.id.tvKey);
        btnMatchType = findViewById(R.id.btnMatchType);
        btnPress = findViewById(R.id.btnPress);
        btnAction = findViewById(R.id.btnAction);
        btnPickApp = findViewById(R.id.btnPickApp);
        btnGlobalPick = findViewById(R.id.btnGlobalPick);
        btnVolumePick = findViewById(R.id.btnVolumePick);
        cbSwallow = findViewById(R.id.cbSwallow);
        btnDelete = findViewById(R.id.btnDelete);

        String ruleId = getIntent().getStringExtra("ruleId");
        if (ruleId != null && !ruleId.isEmpty()) {
            Rule existing = RuleStore.get().find(ruleId);
            rule = existing != null ? existing.copy() : new Rule();
            isNew = false;
        } else {
            rule = new Rule();
            isNew = true;
            int scan = getIntent().getIntExtra("scan", -1);
            int keyCode = getIntent().getIntExtra("keyCode", -1);
            String device = getIntent().getStringExtra("device");
            int press = getIntent().getIntExtra("press", 0);
            rule.press = press;
            rule.deviceFilter = device == null || "a11y".equals(device) ? "" : device;
            if (scan >= 0) {
                rule.matchType = Rule.MATCH_SCAN;
                rule.code = scan;
            } else if (keyCode >= 0) {
                rule.matchType = Rule.MATCH_KEY;
                rule.code = keyCode;
            }
        }

        btnMatchType.setOnClickListener(v -> {
            rule.matchType = rule.matchType == Rule.MATCH_SCAN ? Rule.MATCH_KEY : Rule.MATCH_SCAN;
            render();
        });

        btnPress.setOnClickListener(v -> {
            rule.press = (rule.press + 1) % 3;
            render();
        });

        btnAction.setOnClickListener(v -> {
            final String[] labels = new String[ACTIONS.length];
            for (int i = 0; i < ACTIONS.length; i++) labels[i] = Rule.actionName(ACTIONS[i]);
            new AlertDialog.Builder(this)
                    .setTitle("选择动作")
                    .setItems(labels, (d, which) -> {
                        rule.actionType = ACTIONS[which];
                        render();
                    })
                    .show();
        });

        btnPickApp.setOnClickListener(v -> pickApp());

        btnGlobalPick.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("系统动作")
                .setItems(GLOBAL_LABELS, (d, which) -> {
                    rule.actionArg = GLOBAL_VALUES[which];
                    render();
                })
                .show());

        btnVolumePick.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("音量动作")
                .setItems(VOLUME_LABELS, (d, which) -> {
                    rule.actionArg = VOLUME_VALUES[which];
                    render();
                })
                .show());

        findViewById(R.id.btnSave).setOnClickListener(v -> save());

        btnDelete.setOnClickListener(v -> {
            if (isNew) {
                finish();
                return;
            }
            new AlertDialog.Builder(this)
                    .setTitle("删除规则")
                    .setPositiveButton("删除", (d, w) -> {
                        RuleStore.get().delete(rule.id);
                        finish();
                    })
                    .setNegativeButton("取消", null)
                    .show();
        });

        btnDelete.setVisibility(isNew ? View.GONE : View.VISIBLE);
        render();
    }

    private void render() {
        String codeText;
        if (rule.matchType == Rule.MATCH_SCAN) {
            codeText = rule.code >= 0 ? "0x" + Integer.toHexString(rule.code).toUpperCase() : "";
        } else {
            codeText = String.valueOf(rule.code);
        }
        if (!etCode.hasFocus()) {
            etCode.setText(codeText);
        }
        tvKey.setText(rule.matchType == Rule.MATCH_SCAN
                ? "原始用法码（HID usage）" : "Android 按键码");
        btnMatchType.setText("匹配方式：" + (rule.matchType == Rule.MATCH_SCAN ? "原始用法码" : "按键码"));
        btnPress.setText("触发：" + Rule.pressName(rule.press));
        btnAction.setText("动作：" + Rule.actionName(rule.actionType));

        btnPickApp.setVisibility(Rule.A_APP.equals(rule.actionType) ? View.VISIBLE : View.GONE);
        btnGlobalPick.setVisibility(Rule.A_GLOBAL.equals(rule.actionType) ? View.VISIBLE : View.GONE);
        btnVolumePick.setVisibility(Rule.A_VOLUME.equals(rule.actionType) ? View.VISIBLE : View.GONE);
        etArg.setVisibility(Rule.A_VOICE.equals(rule.actionType) ? View.GONE : View.VISIBLE);

        if (!etArg.hasFocus()) {
            etArg.setText(rule.actionArg);
        }
        if (Rule.A_APP.equals(rule.actionType)) {
            etArg.setHint("应用包名，例如 com.ss.android.ugc.aweme");
        } else if (Rule.A_URL.equals(rule.actionType)) {
            etArg.setHint("https://…");
        } else if (Rule.A_TEXT.equals(rule.actionType)) {
            etArg.setHint("要粘贴到输入框的文字");
        } else if (Rule.A_GLOBAL.equals(rule.actionType)) {
            etArg.setHint("系统动作参数");
        } else if (Rule.A_VOLUME.equals(rule.actionType)) {
            etArg.setHint("音量动作参数");
        }
    }

    private void pickApp() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
        final List<String> labels = new ArrayList<>();
        final List<String> pkgs = new ArrayList<>();
        for (ResolveInfo ri : list) {
            CharSequence label = ri.loadLabel(pm);
            labels.add(label == null ? ri.activityInfo.packageName : label.toString());
            pkgs.add(ri.activityInfo.packageName);
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) order.add(i);
        Collections.sort(order, new Comparator<Integer>() {
            @Override
            public int compare(Integer a, Integer b) {
                return labels.get(a).compareToIgnoreCase(labels.get(b));
            }
        });
        final String[] shown = new String[order.size()];
        final String[] values = new String[order.size()];
        for (int i = 0; i < order.size(); i++) {
            int idx = order.get(i);
            shown[i] = labels.get(idx) + "\n" + pkgs.get(idx);
            values[i] = pkgs.get(idx);
        }
        new AlertDialog.Builder(this)
                .setTitle("选择应用")
                .setItems(shown, (d, which) -> {
                    rule.actionArg = values[which];
                    etArg.setText(rule.actionArg);
                })
                .show();
    }

    private void save() {
        String codeStr = etCode.getText().toString().trim();
        if (codeStr.isEmpty()) {
            toast("请填写用法码或按键码");
            return;
        }
        try {
            rule.code = codeStr.toLowerCase().startsWith("0x")
                    ? (int) Long.parseLong(codeStr.substring(2), 16)
                    : (int) Long.parseLong(codeStr);
        } catch (Exception e) {
            toast("数值格式不对");
            return;
        }
        rule.actionArg = etArg.getText().toString().trim();
        if (Rule.A_APP.equals(rule.actionType) && rule.actionArg.isEmpty()) {
            toast("请选择要打开的应用");
            return;
        }
        rule.swallow = cbSwallow.isChecked();
        rule.label = Rule.actionName(rule.actionType) + " · " + Rule.pressName(rule.press);
        RuleStore.get().save(rule);
        toast("已保存");
        finish();
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
