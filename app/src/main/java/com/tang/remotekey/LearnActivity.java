package com.tang.remotekey;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

public class LearnActivity extends AppCompatActivity implements KeyEngine.Listener {

    private final List<KeyRecord> items = new ArrayList<>();
    private EventAdapter adapter;
    private TextView tvLast;
    private TextView tvHint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_learn);

        tvLast = findViewById(R.id.tvLast);
        tvHint = findViewById(R.id.tvHint);

        ListView list = findViewById(R.id.list);
        adapter = new EventAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> onPick(items.get(position)));

        findViewById(R.id.btnClear).setOnClickListener(v -> {
            items.clear();
            adapter.notifyDataSetChanged();
            tvLast.setText("等待按键…");
        });

        findViewById(R.id.btnRaw).setOnClickListener(v -> {
            RawKeyService.start(this);
            new AlertDialog.Builder(this)
                    .setTitle("原始通道")
                    .setMessage("监听已启动。若还没授权，在电脑上执行：\n\n"
                            + HelperInstaller.adbCommand(this))
                    .setPositiveButton("知道了", null)
                    .show();
        });

        KeyEngine.get().addListener(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateHint();
    }

    @Override
    protected void onDestroy() {
        KeyEngine.get().removeListener(this);
        super.onDestroy();
    }

    private void updateHint() {
        boolean raw = RawKeyService.isRunning() && KeyEngine.get().rawChannelOnline;
        boolean a11y = A11yKeyService.isConnected();
        tvHint.setText("来源：" + (raw ? "原始通道 ✓ " : "原始通道 ✗ ") + (a11y ? "无障碍 ✓" : "无障碍 ✗")
                + "\n原始通道能看到 HID 用法码，两个键如果在这里显示不同的 scan，就能分开映射。");
    }

    @Override
    public void onKey(final KeyRecord r) {
        runOnUiThread(() -> {
            if (r.action == 2) return;
            if ("atvv".equals(r.source)) {
                tvLast.setText("语音键（ATVV 通道）");
                return;
            }
            items.add(0, r);
            while (items.size() > 60) {
                items.remove(items.size() - 1);
            }
            adapter.notifyDataSetChanged();
            tvLast.setText("来源 " + r.source + " · " + r.describe()
                    + "\n" + (r.action == 0 ? "按下" : "抬起")
                    + "  ·  点下面任意一条给它绑定动作");
        });
    }

    private void onPick(final KeyRecord r) {
        final String[] presses = {"单击", "双击", "长按"};
        new AlertDialog.Builder(this)
                .setTitle("绑定到这颗键")
                .setItems(presses, (d, which) -> {
                    Intent i = new Intent(LearnActivity.this, RuleEditActivity.class);
                    i.putExtra("scan", r.scan);
                    i.putExtra("keyCode", r.keyCode);
                    i.putExtra("device", r.device);
                    i.putExtra("press", which);
                    startActivity(i);
                })
                .show();
    }

    private class EventAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public Object getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.item_event, parent, false);
            }
            KeyRecord r = items.get(position);
            TextView title = v.findViewById(R.id.tvTitle);
            TextView sub = v.findViewById(R.id.tvSub);

            String label;
            if (r.scan >= 0) {
                label = "scan " + r.scanText();
            } else {
                label = "key " + (r.keyCode >= 0 ? r.keyName() : "未知");
            }
            title.setText(label + (r.action == 0 ? "  ↓" : "  ↑"));
            sub.setText(("raw".equals(r.source) ? "原始" : "无障碍")
                    + " · key=" + (r.keyCode >= 0 ? r.keyName() + "(" + r.keyCode + ")" : "无")
                    + " · " + (r.device.isEmpty() ? "-" : r.device));
            return v;
        }
    }
}
