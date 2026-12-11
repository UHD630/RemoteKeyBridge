package com.tang.remotekey;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class RuleStore {

    private static RuleStore instance;

    private final SharedPreferences sp;
    private final List<Rule> rules = new ArrayList<>();

    private RuleStore(Context c) {
        sp = c.getSharedPreferences("rkb_rules", Context.MODE_PRIVATE);
        load();
    }

    public static void init(Context c) {
        if (instance == null) {
            instance = new RuleStore(c);
        }
    }

    public static RuleStore get() {
        if (instance == null) {
            init(App.ctx());
        }
        return instance;
    }

    private void load() {
        rules.clear();
        String raw = sp.getString("data", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                rules.add(Rule.fromJson(arr.getJSONObject(i)));
            }
        } catch (Exception ignored) {
        }
    }

    private void persist() {
        JSONArray arr = new JSONArray();
        for (Rule r : rules) {
            try {
                arr.put(r.toJson());
            } catch (Exception ignored) {
            }
        }
        sp.edit().putString("data", arr.toString()).apply();
    }

    public List<Rule> all() {
        return new ArrayList<>(rules);
    }

    public Rule find(String id) {
        for (Rule r : rules) {
            if (r.id.equals(id)) return r;
        }
        return null;
    }

    public void save(Rule rule) {
        if (rule.id == null || rule.id.isEmpty()) {
            rule.id = UUID.randomUUID().toString().substring(0, 8);
            rules.add(rule);
        } else {
            for (int i = 0; i < rules.size(); i++) {
                if (rules.get(i).id.equals(rule.id)) {
                    rules.set(i, rule);
                    break;
                }
            }
        }
        persist();
    }

    public void delete(String id) {
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).id.equals(id)) {
                rules.remove(i);
                break;
            }
        }
        persist();
    }

    public void setEnabled(String id, boolean enabled) {
        Rule r = find(id);
        if (r != null) {
            r.enabled = enabled;
            persist();
        }
    }
}
