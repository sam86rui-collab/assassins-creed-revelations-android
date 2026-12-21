package ch.plum.acrrecomp;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

final class Launcher {
    interface Actions {
        void play();
        void openMods();
        int activeModCount();
        void importFolder();
        void importZip();
        void cancelImport();
        void onLanguageChanged(String lang);
        void clearJitCache();
        String jitCacheInfo();
        void importDriver();
        void removeDriver(String id);
        void copyLog();
        void exportLog();
        void quit();
    }

    static final int ACCENT = Color.rgb(220, 50, 47), ACCENT2 = Color.rgb(255, 196, 0);
    static final int TEXT = Color.rgb(242, 244, 248), DIM = Color.rgb(165, 172, 184);

    final View root;
    private final Activity a;
    private final Actions act;
    private final SharedPreferences prefs;
    private final LinearLayout panel;
    private final TextView subView, verView, statusTitle, statusText, statusDot;
    private final String versionName;
    private final ProgressBar bar;
    private boolean ready, importing;
    private String page = "main";

    Launcher(Activity a, SharedPreferences prefs, Actions act) {
        this.a = a; this.prefs = prefs; this.act = act;
        FrameLayout fl = new FrameLayout(a);
        fl.addView(new Backdrop(a), new FrameLayout.LayoutParams(-1, -1));

        LinearLayout leftCol = new LinearLayout(a);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setGravity(Gravity.CENTER_VERTICAL);
        leftCol.setPadding(dp(48), dp(24), dp(24), dp(44));

        TextView t1 = text("ASSASSIN'S CREED", 14, DIM, true);
        t1.setLetterSpacing(0.18f);
        TextView t2 = text("REVELATIONS", 30, TEXT, true);
        t2.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        t2.setLetterSpacing(0.06f);
        t2.setPadding(0, dp(-2), 0, dp(16));

        leftCol.addView(t1);
        leftCol.addView(t2);

        ScrollView sv = new ScrollView(a);
        sv.setVerticalScrollBarEnabled(false);
        panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        sv.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        leftCol.addView(sv, new LinearLayout.LayoutParams(dp(360), 0, 1f));

        fl.addView(leftCol, new FrameLayout.LayoutParams(-2, -1, Gravity.START | Gravity.CENTER_VERTICAL));

        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(12), dp(20), dp(12));
        card.setBackground(round(Color.argb(205, 10, 12, 16), dp(4), Color.argb(45, 255, 255, 255)));

        LinearLayout statusHeader = new LinearLayout(a);
        statusHeader.setOrientation(LinearLayout.HORIZONTAL);
        statusHeader.setGravity(Gravity.CENTER_VERTICAL);

        statusDot = text("● ", 11, Color.rgb(76, 175, 80), true);
        statusTitle = text("", 12, TEXT, true);
        statusTitle.setLetterSpacing(0.08f);
        statusHeader.addView(statusDot);
        statusHeader.addView(statusTitle);

        statusText = text("", 11, DIM, false);
        statusText.setPadding(0, dp(3), 0, 0);

        boolean hasAot = MainActivity.hasBundledAot(a);
        int subRes = hasAot ? R.string.app_subtitle_aot : (MainActivity.nativeIsLazyJit() ? R.string.app_subtitle_lazy : R.string.app_subtitle);
        subView = text(S.t(subRes), 10, Color.argb(170, 165, 172, 184), false);
        subView.setPadding(0, dp(2), 0, 0);

        String ver = "";
        try { ver = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        versionName = hasAot ? "v" + ver + " · ARM64 AOT" : (MainActivity.nativeIsLazyJit() ? "v" + ver + " · Lazy JIT" : "v" + ver);
        verView = text(versionName, 10, Color.argb(140, 165, 172, 184), false);

        bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setVisibility(View.GONE);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT2));

        card.addView(statusHeader);
        card.addView(statusText);
        card.addView(subView);
        card.addView(verView);
        card.addView(bar, new LinearLayout.LayoutParams(dp(230), dp(8)));

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        cardLp.rightMargin = dp(32);
        cardLp.bottomMargin = dp(38);
        fl.addView(card, cardLp);

        FrameLayout footer = new FrameLayout(a);
        footer.setPadding(dp(32), 0, dp(32), dp(12));
        TextView hintView = text("Ⓐ  SELECT", 11, Color.argb(190, 220, 225, 235), true);
        hintView.setLetterSpacing(0.06f);
        footer.addView(hintView, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM));

        TextView authorView = text("by sam86rui", 11, Color.argb(180, 220, 225, 235), false);
        authorView.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        footer.addView(authorView, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.BOTTOM));

        fl.addView(footer, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        root = fl;
    }

    void refreshTexts() {
        int subRes = MainActivity.hasBundledAot(a) ? R.string.app_subtitle_aot : (MainActivity.nativeIsLazyJit() ? R.string.app_subtitle_lazy : R.string.app_subtitle);
        subView.setText(S.t(subRes));
        verView.setText(versionName);
        if (!importing) statusTitle.setText(S.t(ready ? R.string.status_ready : R.string.status_none).toUpperCase());
        refreshPage();
    }

    void setReady(boolean ready, String detail) {
        this.ready = ready;
        if (importing) return;
        statusDot.setTextColor(ready ? Color.rgb(76, 175, 80) : Color.rgb(255, 193, 7));
        statusTitle.setText(S.t(ready ? R.string.status_ready : R.string.status_none).toUpperCase());
        statusTitle.setTextColor(TEXT);
        statusText.setText(detail);
        bar.setVisibility(View.GONE);
        if (page.equals("main")) showMain();
    }

    void importStarted() {
        importing = true;
        statusDot.setTextColor(ACCENT2);
        statusTitle.setText(S.t(R.string.status_importing).toUpperCase());
        statusText.setText(S.t(R.string.status_counting));
        bar.setVisibility(View.VISIBLE); bar.setProgress(0);
        page = "import-run";
        panel.removeAllViews();
        View c = menuItem(S.t(R.string.btn_cancel), false, x -> act.cancelImport());
        panel.addView(c);
        c.requestFocus();
    }

    void importProgress(String file, long done, long total, long bps) {
        if (total > 0) bar.setProgress((int) (1000.0 * done / total));
        String eta = "";
        if (bps > 0 && total > done) {
            long s = (total - done) / bps;
            eta = S.f(R.string.import_eta, s / 60, s % 60);
        }
        statusText.setText(S.f(R.string.import_progress, done / 1e9, total / 1e9, bps / 1e6, eta, file));
    }

    void importFinished(boolean ok, String msg) {
        importing = false;
        bar.setVisibility(View.GONE);
        statusDot.setTextColor(ok ? Color.rgb(76, 175, 80) : Color.rgb(244, 67, 54));
        statusTitle.setText(S.t(ok ? R.string.status_ready : R.string.status_import_failed).toUpperCase());
        statusText.setText(msg);
        ready = ok || ready;
        showMain();
    }

    boolean back() {
        if (importing) return true;
        if (!page.equals("main")) { showMain(); return true; }
        return false;
    }

    void showMain() {
        page = "main";
        panel.removeAllViews();
        View play = menuItem(S.t(R.string.btn_play), true, x -> { if (ready) act.play(); });
        play.setEnabled(ready);
        play.setAlpha(ready ? 1f : 0.35f);
        panel.addView(play);
        panel.addView(menuItem(S.t(ready ? R.string.btn_reimport : R.string.btn_import) + "...", !ready, x -> showImport()));
        int activeMods = act.activeModCount();
        panel.addView(menuItem(activeMods > 0 ? S.f(R.string.btn_mods_active, activeMods) : S.t(R.string.btn_mods), false, x -> act.openMods()));
        panel.addView(menuItem(S.t(R.string.btn_settings), false, x -> showSettings()));
        panel.addView(menuItem(S.t(R.string.btn_quit), false, x -> act.quit()));
        panel.getChildAt(ready ? 0 : 1).requestFocus();
    }

    void showImport() {
        page = "import";
        panel.removeAllViews();
        TextView info = text(S.t(R.string.import_info), 12, DIM, false);
        info.setPadding(dp(4), 0, dp(4), dp(8));
        panel.addView(info);
        View f = menuItem(S.t(R.string.btn_pick_folder), true, x -> act.importFolder());
        panel.addView(f);
        panel.addView(menuItem(S.t(R.string.btn_pick_zip), false, x -> act.importZip()));
        panel.addView(menuItem(S.t(R.string.btn_back), false, x -> showMain()));
        f.requestFocus();
    }
    static final String[] SETTING_KEYS = { "lang", "driver", "res", "gfx", "fps", "touch", "log" };
    static final int[] SETTING_LABELS = { R.string.set_lang, R.string.set_driver, R.string.set_res, R.string.set_gfx, R.string.set_fps, R.string.set_touch, R.string.set_log };
    static final String[] SETTING_VALS = { "English|German|French|Italian|Spanish", "auto|turnip|system", "native|900|720|540", "ingame|high|medium|low", "30|60", "auto|on|off", "0|1" };

        static final int[] SETTING_VAL_LABELS = { 0, R.string.set_driver_vals, R.string.set_res_vals, R.string.set_gfx_vals, R.string.set_fps_vals, R.string.set_touch_vals, R.string.set_log_vals };
    static final String[] LANG_NAMES = { "English", "Deutsch", "Français", "Italiano", "Español" };

    static String get(SharedPreferences p, String key) {
        if (key.equals("lang") && !p.contains("lang")) return S.defaultLang();
        for (int i = 0; i < SETTING_KEYS.length; i++)
            if (SETTING_KEYS[i].equals(key)) return p.getString(key, SETTING_VALS[i].split("\\|")[0]);
        return "";
    }

    void refreshPage() {
        switch (page) {
            case "settings": showSettings(); break;
            case "import": showImport(); break;
            default: showMain();
        }
    }

    void showSettings() {
        page = "settings";
        panel.removeAllViews();
        View first = null;
        for (int idx = 0; idx < SETTING_KEYS.length; idx++) {
            final String key = SETTING_KEYS[idx];
            final int labelRes = SETTING_LABELS[idx];
            if (key.equals("driver")) {
                final java.util.List<VulkanDriverManager.CustomDriver> customList = VulkanDriverManager.list(a);
                final java.util.List<String> vals = new java.util.ArrayList<>();
                final java.util.List<String> labels = new java.util.ArrayList<>();
                String[] baseVals = SETTING_VALS[idx].split("\\|");
                String[] baseLabels = S.list(SETTING_VAL_LABELS[idx]);
                for (int k = 0; k < baseVals.length; k++) {
                    vals.add(baseVals[k]);
                    labels.add(k < baseLabels.length ? baseLabels[k] : baseVals[k]);
                }
                for (VulkanDriverManager.CustomDriver cd : customList) {
                    vals.add("custom:" + cd.id);
                    labels.add(S.f(R.string.drv_custom, cd.name));
                }
                TextView b = (TextView) menuItem("", false, null);
                Runnable refresh = () -> {
                    String cur = get(prefs, key);
                    int i = vals.indexOf(cur);
                    if (i < 0) i = 0;
                    b.setText(S.f(R.string.setting_line, S.t(labelRes), labels.get(i)));
                };
                refresh.run();
                b.setOnClickListener(x -> {
                    String cur = get(prefs, key);
                    int i = vals.indexOf(cur);
                    if (i < 0) i = 0;
                    prefs.edit().putString(key, vals.get((i + 1) % vals.size())).apply();
                    showSettings();
                });
                panel.addView(b);
                if (first == null) first = b;
                panel.addView(menuItem(S.t(R.string.btn_import_driver), false, x -> act.importDriver()));
                VulkanDriverManager.CustomDriver sel = VulkanDriverManager.findSelected(a, prefs);
                if (sel != null) {
                    panel.addView(menuItem(S.f(R.string.btn_remove_driver, sel.name), false, x -> {
                        act.removeDriver(sel.id);
                        showSettings();
                    }));
                }
                continue;
            }
            final String[] vals = SETTING_VALS[idx].split("\\|");
            final String[] labels = SETTING_VAL_LABELS[idx] == 0 ? LANG_NAMES : S.list(SETTING_VAL_LABELS[idx]);
            TextView b = (TextView) menuItem("", false, null);
            Runnable refresh = () -> {
                String cur = get(prefs, key);
                int i = 0; for (int k = 0; k < vals.length; k++) if (vals[k].equals(cur)) i = k;
                b.setText(S.f(R.string.setting_line, S.t(labelRes), labels[i]));
            };
            refresh.run();
            b.setOnClickListener(x -> {
                String cur = get(prefs, key);
                int i = 0; for (int k = 0; k < vals.length; k++) if (vals[k].equals(cur)) i = k;
                String next = vals[(i + 1) % vals.length];
                prefs.edit().putString(key, next).apply();
                if (key.equals("lang")) act.onLanguageChanged(next);
                else refresh.run();
            });
            panel.addView(b);
            if (first == null) first = b;
        }
        if (MainActivity.nativeIsLazyJit()) {
            String info = act.jitCacheInfo();
            String label = info != null && !info.isEmpty() ? S.f(R.string.btn_clear_jit_size, info) : S.t(R.string.btn_clear_jit);
            panel.addView(menuItem(label, false, x -> { act.clearJitCache(); showSettings(); }));
        }
        panel.addView(menuItem(S.t(R.string.btn_copy_log), false, x -> act.copyLog()));
        panel.addView(menuItem(S.t(R.string.btn_export_log), false, x -> act.exportLog()));
        panel.addView(menuItem(S.t(R.string.btn_back), false, x -> showMain()));
        if (first != null) first.requestFocus();
    }

    void setStatusNotice(String msg) { statusText.setText(msg); }

    private View menuItem(String label, boolean primary, View.OnClickListener l) {
        final String cleanLabel = label.toUpperCase();
        TextView b = text(cleanLabel, primary ? 16 : 13, TEXT, true);
        b.setLetterSpacing(0.10f);
        b.setPadding(dp(4), dp(8), dp(12), dp(8));
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setOnFocusChangeListener((v, f) -> {
            TextView tv = (TextView) v;
            if (f) {
                tv.setText("▸ " + cleanLabel);
                tv.setTextColor(Color.WHITE);
                tv.setShadowLayer(8f, 0f, 0f, Color.argb(180, 220, 50, 47));
            } else {
                tv.setText(cleanLabel);
                tv.setTextColor(Color.argb(200, 220, 225, 235));
                tv.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT);
            }
        });
        if (l != null) b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(2);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable round(int fill, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(radius);
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private int dp(float v) { return Math.round(v * a.getResources().getDisplayMetrics().density); }

    private static final class Backdrop extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        Backdrop(Activity a) { super(a); }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            p.setShader(new LinearGradient(0, 0, w, h, Color.rgb(18, 16, 22), Color.rgb(6, 7, 10), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(new LinearGradient(w * 0.45f, 0, w, h, Color.argb(85, 165, 32, 32), Color.argb(0, 165, 32, 32), Shader.TileMode.CLAMP));
            path.reset();
            path.moveTo(w * 0.55f, 0); path.lineTo(w, 0); path.lineTo(w, h); path.lineTo(w * 0.35f, h); path.close();
            c.drawPath(path, p);
            p.setShader(new LinearGradient(0, 0, w * 0.5f, 0, Color.argb(210, 4, 5, 8), Color.argb(0, 4, 5, 8), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w * 0.5f, h, p);
            p.setShader(null);
        }
    }
}
