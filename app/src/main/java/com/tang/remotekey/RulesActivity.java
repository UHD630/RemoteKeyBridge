package com.tang.remotekey;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

public class RulesActivity extends AppCompatActivity {

    private RuleAdapter adapter;
    private TextView tvEmpty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_rules);

        tvEmpty = findViewById(R.id.tvEmpty);
        ListView list = findViewById(R.id.list);
        adapter = new RuleAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            Rule r = RuleStore.get().all().get(position);
            Intent i = new Intent(this, RuleEditActivity.class);
            i.putExtra("ruleId", r.id);
            startActivity(i);
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            final Rule r = RuleStore.get().all().get(position);
            new AlertDialog.Builder(this)
                    .setTitle("删除规则")
                    .setMessage(r.describe())
                    .setPositiveButton("删除", (d, w) -> {
                        RuleStore.get().delete(r.id);
                        refresh();
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return true;
        });

        findViewById(R.id.btnAdd).setOnClickListener(v ->
                startActivity(new Intent(this, RuleEditActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        tvEmpty.setVisibility(RuleStore.get().all().isEmpty() ? View.VISIBLE : View.GONE);
    }

    private class RuleAdapter extends BaseAdapter {

        @Override
        public int getCount() {
            return RuleStore.get().all().size();
        }

        @Override
        public Object getItem(int position) {
            return RuleStore.get().all().get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = getLayoutInflater().inflate(R.layout.item_rule, parent, false);
            }
            List<Rule> rules = RuleStore.get().all();
            final Rule r = rules.get(position);
            TextView title = v.findViewById(R.id.tvTitle);
            TextView sub = v.findViewById(R.id.tvSub);
            Switch sw = v.findViewById(R.id.swOn);

            String name = r.label == null || r.label.isEmpty() ? r.describe() : r.label;
            title.setText(name);
            title.setTextColor(getResources().getColor(r.enabled ? R.color.text : R.color.sub));
            sub.setText(r.describe() + (r.swallow ? " · 拦原键" : ""));
            sw.setOnCheckedChangeListener(null);
            sw.setChecked(r.enabled);
            sw.setOnCheckedChangeListener((buttonView, isChecked) ->
                    RuleStore.get().setEnabled(r.id, isChecked));
            return v;
        }
    }
}
