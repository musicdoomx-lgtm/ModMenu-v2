package com.example.modmenu;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Menu melayang + penjalan gesture. */
public class MenuService extends AccessibilityService {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private Context ui;
    private SharedPreferences prefs;

    private static final int GOLD = 0xFFD4AF37;
    private static final int BLACK = 0xF50B0B0B;
    private static final int DARK = 0xFF191919;
    private static final int CREAM = 0xFFF5E6B3;
    private static final int MAX_TARGETS = 10;

    private final List<TextView> targets = new ArrayList<>();
    private LinearLayout panel, body, clickerPopup, scriptPopup;
    private TextView count;
    private EditText interval, editor;
    private Button stopButton;
    private boolean running = false;

    private int run = 0; // berubah tiap start/stop supaya callback lama diabaikan

    @Override
    protected void onServiceConnected() {
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        ui = new ContextThemeWrapper(this, android.R.style.Theme_Material);
        prefs = getSharedPreferences("menu", MODE_PRIVATE);
        buildClickerPopup();
        buildScriptPopup();
        buildPanel();
    }

    private WindowManager.LayoutParams params(int w, int h, int x, int y) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = x;
        lp.y = y;
        return lp;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable box(int fill, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), GOLD);
        return d;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(ui);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(box(BLACK, 14));
        card.setPadding(dp(10), dp(8), dp(10), dp(10));
        return card;
    }

    private TextView heading(String text) {
        TextView t = new TextView(ui);
        t.setText(text);
        t.setTextColor(GOLD);
        t.setTextSize(16);
        t.setTypeface(Typeface.SERIF, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(4), dp(8), dp(4), dp(8));
        return t;
    }

    private void buildPanel() {
        panel = card();
        TextView title = heading("\u265B MOD MENU \u265B");
        panel.addView(title);

        stopButton = button("STOP", v -> stop());
        stopButton.setVisibility(View.GONE);
        add(panel, stopButton);

        body = new LinearLayout(ui);
        body.setOrientation(LinearLayout.VERTICAL);
        panel.addView(body);
        add(body, button("Auto Clicker", v -> show(clickerPopup)));
        add(body, button("Script", v -> show(scriptPopup)));

        WindowManager.LayoutParams lp =
                params(dp(170), WindowManager.LayoutParams.WRAP_CONTENT, dp(8), dp(60));
        draggable(title, panel, lp);
        title.setOnClickListener(v -> body.setVisibility(
                body.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        wm.addView(panel, lp);
    }

    /** Popup dengan judul yang bisa digeser dan tombol tutup. */
    private LinearLayout popup(String name) {
        LinearLayout popup = card();
        TextView title = heading(name);
        popup.addView(title);
        popup.setVisibility(View.GONE);
        WindowManager.LayoutParams lp =
                params(dp(260), WindowManager.LayoutParams.WRAP_CONTENT, dp(60), dp(130));
        popup.setTag(lp);
        draggable(title, popup, lp);
        wm.addView(popup, lp);
        return popup;
    }

    private void buildClickerPopup() {
        clickerPopup = popup("AUTO CLICKER");

        count = heading("");
        clickerPopup.addView(count);

        LinearLayout row = new LinearLayout(ui);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(48), 1);
        half.setMargins(dp(3), dp(3), dp(3), dp(3));
        row.addView(button("\u2212", v -> removeTarget()), half);
        row.addView(button("+", v -> addTarget()), half);
        clickerPopup.addView(row);

        interval = field(prefs.getString("interval", "500"), "Jeda antar klik (ms)");
        interval.setInputType(InputType.TYPE_CLASS_NUMBER);
        add(clickerPopup, interval);

        add(clickerPopup, button("Mulai", v -> startClicker()));
        add(clickerPopup, button("Tutup", v -> show(null)));
        updateCount();
    }

    private void buildScriptPopup() {
        scriptPopup = popup("SCRIPT AUTOHOTKEY");

        // Kunci baru supaya script format lama tidak ikut termuat
        editor = field(prefs.getString("ahk",
                "Loop 5\n{\n    Click 500, 1000\n    Sleep 500\n}"), "Tempel script di sini");
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setGravity(Gravity.TOP);
        editor.setMinLines(6);
        editor.setMaxLines(10);
        add(scriptPopup, editor);

        add(scriptPopup, button("Jalankan", v -> start(editor.getText().toString())));
        add(scriptPopup, button("Tutup", v -> show(null)));
    }

    private EditText field(String text, String hint) {
        EditText field = new EditText(ui);
        field.setText(text);
        field.setHint(hint);
        field.setTextSize(14);
        field.setTextColor(CREAM);
        field.setHintTextColor(0x88D4AF37);
        field.setBackground(box(DARK, 8));
        field.setPadding(dp(10), dp(8), dp(10), dp(8));
        typable(field);
        return field;
    }

    private void add(LinearLayout parent, View child) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        parent.addView(child, lp);
    }

    /** Menampilkan satu popup (atau tidak sama sekali). Target hanya tampil di Auto Clicker. */
    private void show(View popup) {
        setTyping(false);
        clickerPopup.setVisibility(popup == clickerPopup ? View.VISIBLE : View.GONE);
        scriptPopup.setVisibility(popup == scriptPopup ? View.VISIBLE : View.GONE);
        if (popup == clickerPopup && targets.isEmpty()) addTarget();
        for (View t : targets) {
            t.setVisibility(popup == clickerPopup ? View.VISIBLE : View.GONE);
        }
    }

    private void addTarget() {
        if (targets.size() >= MAX_TARGETS) {
            toast("Maksimal " + MAX_TARGETS + " clicker");
            return;
        }
        int i = targets.size();
        TextView target = heading(String.valueOf(i + 1));
        target.setTextSize(18);
        GradientDrawable circle = box(0xCC0B0B0B, 24);
        circle.setStroke(dp(3), GOLD);
        target.setBackground(circle);
        WindowManager.LayoutParams lp = params(dp(48), dp(48),
                dp(40 + (i % 5) * 56), dp(440 + (i / 5) * 56));
        target.setTag(lp);
        draggable(target, target, lp);
        wm.addView(target, lp);
        targets.add(target);
        updateCount();
    }

    private void removeTarget() {
        if (targets.isEmpty()) return;
        wm.removeView(targets.remove(targets.size() - 1));
        updateCount();
    }

    private void updateCount() {
        count.setText("Jumlah clicker: " + targets.size());
    }

    private void setTargetsTouchable(boolean touchable) {
        for (View t : targets) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) t.getTag();
            if (touchable) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            wm.updateViewLayout(t, lp);
        }
    }

    private Button button(String text, View.OnClickListener action) {
        Button b = new Button(ui);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(GOLD);
        b.setTypeface(Typeface.SERIF, Typeface.BOLD);
        b.setBackground(box(DARK, 10));
        b.setOnClickListener(action);
        return b;
    }

    /** Window hanya menerima fokus saat mengetik, supaya aplikasi di belakang tetap normal. */
    private void typable(EditText field) {
        field.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) setTyping(true);
            return false;
        });
    }

    private void setTyping(boolean typing) {
        for (View popup : new View[]{clickerPopup, scriptPopup}) {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) popup.getTag();
            if (typing && popup.getVisibility() == View.VISIBLE) {
                lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            } else {
                InputMethodManager imm =
                        (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                imm.hideSoftInputFromWindow(popup.getWindowToken(), 0);
                lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            }
            wm.updateViewLayout(popup, lp);
        }
    }

    private void draggable(View handle, View window, WindowManager.LayoutParams lp) {
        float[] down = new float[4];
        boolean[] moved = new boolean[1];
        handle.setOnTouchListener((v, e) -> {
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    down[2] = lp.x;
                    down[3] = lp.y;
                    moved[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - down[0];
                    float dy = e.getRawY() - down[1];
                    if (Math.abs(dx) + Math.abs(dy) > dp(8)) moved[0] = true;
                    if (moved[0]) {
                        lp.x = (int) (down[2] + dx);
                        lp.y = (int) (down[3] + dy);
                        wm.updateViewLayout(window, lp);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (!moved[0]) v.performClick();
                    else if (targets.contains(window)) window.post(() -> showPosition(window));
                    return true;
                default:
                    return false;
            }
        });
    }

    /** Koordinat ini bisa dipakai di script: Click x, y */
    private void showPosition(View target) {
        int[] xy = new int[2];
        target.getLocationOnScreen(xy);
        toast("Click " + (xy[0] + target.getWidth() / 2) + ", "
                + (xy[1] + target.getHeight() / 2));
    }

    private void startClicker() {
        int ms;
        try {
            ms = Integer.parseInt(interval.getText().toString());
        } catch (NumberFormatException e) {
            toast("Isi jeda dalam milidetik");
            return;
        }
        if (targets.isEmpty()) {
            toast("Tambah clicker dulu dengan tombol +");
            return;
        }
        StringBuilder source = new StringBuilder("Loop {\n");
        for (View t : targets) {
            int[] xy = new int[2];
            t.getLocationOnScreen(xy);
            source.append("Click ").append(Math.max(xy[0] + t.getWidth() / 2, 0))
                    .append(", ").append(Math.max(xy[1] + t.getHeight() / 2, 0))
                    .append("\nSleep ").append(Math.max(ms, 20)).append('\n');
        }
        start(source.append('}').toString());
    }

    private void start(String source) {
        Script script;
        try {
            script = Script.parse(source);
        } catch (IllegalArgumentException e) {
            toast(e.getMessage());
            return;
        }
        prefs.edit()
                .putString("ahk", editor.getText().toString())
                .putString("interval", interval.getText().toString())
                .apply();
        // Sembunyikan popup dan buat target tembus sentuh agar tidak menghalangi klik
        boolean clicking = clickerPopup.getVisibility() == View.VISIBLE;
        show(null);
        if (clicking) {
            for (View t : targets) t.setVisibility(View.VISIBLE);
        }
        setTargetsTouchable(false);
        body.setVisibility(View.GONE);
        stopButton.setVisibility(View.VISIBLE);
        running = true;

        int id = ++run;
        handler.postDelayed(() -> step(script, id), 300);
    }

    private void stop() {
        if (!running) return;
        running = false;
        run++;
        handler.removeCallbacksAndMessages(null);
        stopButton.setVisibility(View.GONE);
        body.setVisibility(View.VISIBLE);
        setTargetsTouchable(true);
        for (View t : targets) t.setVisibility(View.GONE);
    }

    private void step(Script script, int id) {
        if (id != run) return;
        Script.Cmd c = script.next();
        if (c == null) {
            stop();
            toast("Script selesai");
            return;
        }
        if (c.op.equals("wait")) {
            handler.postDelayed(() -> step(script, id), Math.max(c.a[0], 1));
            return;
        }

        Path path = new Path();
        path.moveTo(c.a[0], c.a[1]);
        int duration = 30;
        if (c.op.equals("hold")) {
            duration = c.a[2];
        } else if (c.op.equals("swipe")) {
            path.lineTo(c.a[2], c.a[3]);
            duration = c.a[4];
        }

        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                .build();
        boolean sent = dispatchGesture(gesture, new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                handler.postDelayed(() -> step(script, id), 20);
            }

            @Override
            public void onCancelled(GestureDescription g) {
                if (id != run) return;
                stop();
                toast("Dihentikan: gesture dibatalkan");
            }
        }, null);
        if (!sent) {
            stop();
            toast("Gesture gagal dikirim");
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // tidak membaca isi layar
    }

    @Override
    public void onInterrupt() {
        if (panel != null) stop();
    }

    @Override
    public void onDestroy() {
        run++;
        handler.removeCallbacksAndMessages(null);
        if (panel != null) wm.removeView(panel);
        if (clickerPopup != null) wm.removeView(clickerPopup);
        if (scriptPopup != null) wm.removeView(scriptPopup);
        for (View t : targets) wm.removeView(t);
        super.onDestroy();
    }
}
