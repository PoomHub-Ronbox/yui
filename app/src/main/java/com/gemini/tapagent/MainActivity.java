package com.gemini.tapagent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.widget.*;
import java.util.List;

public class MainActivity extends Activity {
    private LinearLayout root;
    private EditText key, model, task, max;
    private CheckBox unlimited, shot;
    private TextView logView;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences s = getSharedPreferences("cfg", MODE_PRIVATE);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 32, 32, 32);
        key = field("Gemini API Key", s.getString("key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        model = field("ชื่อโมเดล", s.getString("model", "gemini-3.8-flash"));
        button("ดึงรายชื่อโมเดล", this::fetchModels);
        task = field("คำสั่งงาน", s.getString("task", ""));
        unlimited = check("ทำงานต่อเนื่องไม่จำกัดก้าว", s.getBoolean("unlimited", false));
        max = field("จำนวนก้าวสูงสุด (0 = ไม่จำกัด)", String.valueOf(s.getInt("max", 30)));
        max.setInputType(InputType.TYPE_CLASS_NUMBER);
        shot = check("แนบภาพหน้าจอ (Android 11+)", s.getBoolean("shot", true));
        button("เปิดสิทธิ์ Accessibility", () -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        button("▶ เริ่ม", () -> {
            save();
            AgentService a = service();
            if (a == null || key.length() == 0 || task.length() == 0) {
                if (a != null) a.startAgent();
                return;
            }
            moveTaskToBack(true);
            a.startAgent();
        });
        button("■ หยุด", () -> { AgentService a = service(); if (a != null) a.stopAgent(); });
        button("แสดงปุ่มลอย", () -> { AgentService a = service(); if (a != null) a.showBubble(); });
        logView = new TextView(this);
        logView.setTextIsSelectable(true);
        root.addView(logView);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(0xFF121212);
        scroll.addView(root);
        setContentView(scroll);
    }

    private EditText field(String hint, String value) {
        TextView label = new TextView(this);
        label.setText(hint);
        root.addView(label);
        EditText e = new EditText(this);
        e.setText(value);
        root.addView(e);
        return e;
    }

    private CheckBox check(String text, boolean value) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setChecked(value);
        root.addView(c);
        return c;
    }

    private void button(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        root.addView(b);
    }

    private AgentService service() {
        AgentService a = AgentService.instance;
        if (a == null) Toast.makeText(this, "ยังไม่ได้เปิด Accessibility Service", Toast.LENGTH_LONG).show();
        return a;
    }

    private void save() {
        int steps;
        try {
            steps = Integer.parseInt(max.getText().toString().trim());
        } catch (NumberFormatException e) {
            steps = 30;
        }
        getSharedPreferences("cfg", MODE_PRIVATE).edit()
                .putString("key", key.getText().toString().trim())
                .putString("model", model.getText().toString().trim())
                .putString("task", task.getText().toString().trim())
                .putInt("max", steps)
                .putBoolean("unlimited", unlimited.isChecked())
                .putBoolean("shot", shot.isChecked())
                .apply();
    }

    private void fetchModels() {
        String apiKey = key.getText().toString();
        new Thread(() -> {
            try {
                List<String> names = new GeminiClient(apiKey).listModels();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    String[] items = names.toArray(new String[0]);
                    new AlertDialog.Builder(this).setTitle("เลือกโมเดล")
                            .setItems(items, (d, i) -> model.setText(items[i])).show();
                });
            } catch (Exception e) {
                AgentService.log("ดึงโมเดลไม่สำเร็จ: " + e.getMessage());
            }
        }).start();
    }

    @Override protected void onResume() {
        super.onResume();
        AgentService.logListener = () -> logView.setText(AgentService.logText());
        logView.setText(AgentService.logText());
    }

    @Override protected void onPause() {
        save();
        AgentService.logListener = null;
        super.onPause();
    }
}
