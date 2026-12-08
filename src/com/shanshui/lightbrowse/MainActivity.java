package com.shanshui.lightbrowse;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    private static final String HOME = "file:///android_asset/home.html";
    private static final String SEARCH = "https://www.baidu.com/s?wd=";
    private static final int MAX_TABS = 8;

    private WebView ui;                 // 顶部工具栏
    private WebView tabsPanel;          // 标签页面板（全屏覆盖）
    private FrameLayout pageBox;        // 网页容器
    private View edge;                  // 顶部下滑感应区

    private final List<WebView> pages = new ArrayList<>();
    private final List<String> tabTitles = new ArrayList<>();
    private int active = 0;
    private boolean panelOpen = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0A1020, 0xFF140A20, 0xFF06100C}));

        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);

        // ---- 工具栏 ----
        ui = buildUi();
        main.addView(ui, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(98)));

        // ---- 网页容器 ----
        pageBox = new FrameLayout(this);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        main.addView(pageBox, plp);

        // ---- 顶部下滑感应 ----
        edge = new View(this);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(22));
        elp.gravity = android.view.Gravity.TOP;
        pageBox.addView(edge, elp);
        edge.setBackgroundColor(Color.TRANSPARENT);
        edge.setOnTouchListener(new View.OnTouchListener() {
            float y0 = 0;
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        y0 = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (e.getRawY() - y0 > dp(46)) {
                            openPanel();
                            return true;
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        return true;
                }
                return false;
            }
        });

        root.addView(main, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- 标签面板 ----
        tabsPanel = new WebView(this);
        tabsPanel.setBackgroundColor(Color.TRANSPARENT);
        WebSettings ts = tabsPanel.getSettings();
        ts.setJavaScriptEnabled(true);
        ts.setDomStorageEnabled(true);
        ts.setAllowFileAccess(true);
        tabsPanel.addJavascriptInterface(new TabBridge(), "Native");
        tabsPanel.setVisibility(View.GONE);
        root.addView(tabsPanel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tabsPanel.loadUrl("file:///android_asset/tabs.html");

        setContentView(root);

        addTab(HOME);
    }

    /* ---------------- 构建 ---------------- */

    private WebView buildUi() {
        WebView v = new WebView(this);
        v.setBackgroundColor(Color.TRANSPARENT);
        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        v.setWebViewClient(new WebViewClient());
        v.addJavascriptInterface(new Bridge(), "Native");
        v.loadUrl("file:///android_asset/ui.html");
        return v;
    }

    private WebView newPage() {
        final WebView v = new WebView(this);
        v.setBackgroundColor(0xFF07080B);

        WebSettings s = v.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString().replace("; wv", ""));

        v.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView w, String url, android.graphics.Bitmap f) {
                if (isActive(w)) pushState();
            }

            @Override
            public void onPageFinished(WebView w, String url) {
                if (isActive(w)) pushState();
                syncTitles();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest req) {
                String u = req.getUrl().toString();
                if (u.startsWith("http://") || u.startsWith("https://")
                        || u.startsWith("file://")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); }
                catch (Exception e) { toast("打不开这个链接"); }
                return true;
            }
        });

        v.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView w, int p) {
                if (!isActive(w)) return;
                try { ui.evaluateJavascript("window.__prog&&window.__prog(" + p + ")", null); }
                catch (Exception e) { }
            }

            @Override
            public void onReceivedTitle(WebView w, String t) {
                int i = pages.indexOf(w);
                if (i >= 0) {
                    tabTitles.set(i, t == null ? "" : t);
                    if (i == active) pushState();
                    syncTitles();
                }
            }
        });

        v.setDownloadListener(new DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                    toast("已交给系统下载");
                } catch (Exception e) {
                    toast("下载失败");
                }
            }
        });

        pageBox.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        v.setVisibility(View.GONE);
        return v;
    }

    private boolean isActive(WebView w) {
        return pages.size() > active && pages.get(active) == w;
    }

    /* ---------------- 标签管理 ---------------- */

    private void addTab(String url) {
        if (pages.size() >= MAX_TABS) {
            toast("最多 " + MAX_TABS + " 个标签");
            return;
        }
        WebView v = newPage();
        pages.add(v);
        tabTitles.add("");
        v.loadUrl(url);
        selectTab(pages.size() - 1);
    }

    private void selectTab(int i) {
        if (i < 0 || i >= pages.size()) return;
        for (int k = 0; k < pages.size(); k++)
            pages.get(k).setVisibility(k == i ? View.VISIBLE : View.GONE);
        active = i;
        edge.bringToFront();
        pushState();
        syncTitles();
    }

    private void closeTab(int i) {
        if (i < 0 || i >= pages.size()) return;
        WebView v = pages.remove(i);
        tabTitles.remove(i);
        pageBox.removeView(v);
        try { v.destroy(); } catch (Exception e) { }
        if (pages.isEmpty()) {
            addTab(HOME);
            return;
        }
        if (active >= pages.size()) active = pages.size() - 1;
        selectTab(active);
    }

    /* ---------------- 面板 ---------------- */

    private void openPanel() {
        if (panelOpen) return;
        panelOpen = true;
        tabsPanel.setVisibility(View.VISIBLE);
        tabsPanel.bringToFront();
        pushTabs();
        try {
            tabsPanel.evaluateJavascript("window.__show&&window.__show()", null);
        } catch (Exception e) { }
    }

    private void closePanel() {
        if (!panelOpen) return;
        panelOpen = false;
        tabsPanel.setVisibility(View.GONE);
    }

    private void pushTabs() {
        try {
            tabsPanel.evaluateJavascript(
                    "window.__tabs&&window.__tabs(" + tabsJson() + ")", null);
        } catch (Exception e) { }
    }

    private String tabsJson() {
        JSONArray arr = new JSONArray();
        try {
            for (int i = 0; i < pages.size(); i++) {
                WebView p = pages.get(i);
                JSONObject o = new JSONObject();
                o.put("i", i);
                String t = tabTitles.size() > i ? tabTitles.get(i) : "";
                if (t == null || t.length() == 0) {
                    String u = p.getUrl();
                    t = (u == null) ? "新标签页" : u;
                }
                o.put("t", t);
                o.put("u", p.getUrl() == null ? "" : p.getUrl());
                o.put("a", i == active);
                arr.put(o);
            }
        } catch (Exception e) { }
        return arr.toString();
    }

    private void syncTitles() {
        try {
            String js = "window.__tabbar&&window.__tabbar(" + tabsJson() + ")";
            ui.evaluateJavascript(js, null);
        } catch (Exception e) { }
        if (panelOpen) pushTabs();
    }

    /* ---------------- 状态 ---------------- */

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", " ").replace("\r", " ");
    }

    private void pushState() {
        if (pages.size() <= active) return;
        WebView p = pages.get(active);
        try {
            String js = "window.__state&&window.__state({"
                    + "back:" + p.canGoBack() + ","
                    + "fwd:" + p.canGoForward() + ","
                    + "url:'" + esc(p.getUrl()) + "',"
                    + "title:'" + esc(p.getTitle()) + "'})";
            ui.evaluateJavascript(js, null);
        } catch (Exception e) { }
    }

    private void loadUrl(String raw) {
        if (raw == null || pages.size() <= active) return;
        String u = raw.trim();
        if (u.length() == 0) return;
        WebView p = pages.get(active);

        if (u.contains("://")) {
            p.loadUrl(u);
            return;
        }
        if (u.matches("^[a-zA-Z0-9\\-]+(\\.[a-zA-Z0-9\\-]+)+.*$")) {
            p.loadUrl("https://" + u);
            return;
        }
        try {
            p.loadUrl(SEARCH + java.net.URLEncoder.encode(u, "UTF-8"));
        } catch (Exception e) {
            p.loadUrl(SEARCH + u);
        }
    }

    private void toast(final String m) {
        runOnUiThread(new Runnable() {
            public void run() {
                Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onBackPressed() {
        if (panelOpen) { closePanel(); return; }
        if (pages.size() > active && pages.get(active).canGoBack()) {
            pages.get(active).goBack();
            return;
        }
        super.onBackPressed();
    }

    /* ---------------- 工具栏桥 ---------------- */

    public class Bridge {

        @JavascriptInterface
        public void go(final String url) {
            runOnUiThread(new Runnable() { public void run() { loadUrl(url); } });
        }

        @JavascriptInterface
        public void back() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (pages.size() > active && pages.get(active).canGoBack())
                        pages.get(active).goBack();
                }
            });
        }

        @JavascriptInterface
        public void forward() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (pages.size() > active && pages.get(active).canGoForward())
                        pages.get(active).goForward();
                }
            });
        }

        @JavascriptInterface
        public void reload() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (pages.size() > active) pages.get(active).reload();
                }
            });
        }

        @JavascriptInterface
        public void home() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (pages.size() > active) pages.get(active).loadUrl(HOME);
                }
            });
        }

        @JavascriptInterface
        public void stop() {
            runOnUiThread(new Runnable() {
                public void run() {
                    if (pages.size() > active) pages.get(active).stopLoading();
                }
            });
        }

        @JavascriptInterface
        public void openTabs() {
            runOnUiThread(new Runnable() { public void run() { openPanel(); } });
        }

        @JavascriptInterface
        public String tabList() { return tabsJson(); }

        @JavascriptInterface
        public void tabSelect(final int i) {
            runOnUiThread(new Runnable() { public void run() { selectTab(i); } });
        }

        @JavascriptInterface
        public void tabClose(final int i) {
            runOnUiThread(new Runnable() { public void run() { closeTab(i); } });
        }

        @JavascriptInterface
        public void tabNew() {
            runOnUiThread(new Runnable() { public void run() { addTab(HOME); } });
        }

        @JavascriptInterface
        public String currentUrl() {
            if (pages.size() <= active) return "";
            String u = pages.get(active).getUrl();
            return u == null ? "" : u;
        }

        @JavascriptInterface
        public void openExternal(String url) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
            catch (Exception e) { toast("没有可用的应用打开"); }
        }

        @JavascriptInterface
        public void toast(String m) { MainActivity.this.toast(m); }
    }

    /* ---------------- 标签面板桥 ---------------- */

    public class TabBridge {

        @JavascriptInterface
        public String listJson() { return tabsJson(); }

        @JavascriptInterface
        public void select(final int i) {
            runOnUiThread(new Runnable() {
                public void run() { selectTab(i); closePanel(); }
            });
        }

        @JavascriptInterface
        public void close(final int i) {
            runOnUiThread(new Runnable() {
                public void run() { closeTab(i); pushTabs(); }
            });
        }

        @JavascriptInterface
        public void add() {
            runOnUiThread(new Runnable() {
                public void run() { addTab(HOME); closePanel(); }
            });
        }

        @JavascriptInterface
        public void dismiss() {
            runOnUiThread(new Runnable() { public void run() { closePanel(); } });
        }

        @JavascriptInterface
        public void toast(String m) { MainActivity.this.toast(m); }
    }
}
