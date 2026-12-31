package com.rainalert.app;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.GeolocationPermissions;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Google Maps' own website inside the app. Tapping a place there brings its name and position straight back. */
public class GooglePick extends Activity {
    private static final int NAVY = 0xFF17324D, YELLOW = 0xFFFFC83D;
    /** The person wants the app's own map instead, or Google's page did not open. */
    static final int OTHER = RESULT_FIRST_USER;
    private final Handler wait = new Handler(Looper.getMainLooper());
    WebView web;

    static Uri search(String query, Prefs.Place near) {
        String at = "@" + near.lat + "," + near.lon;
        return Uri.parse("https://www.google.com/maps/" + (query.isEmpty() ? at + ",15z" : "search/" + Uri.encode(query) + "/" + at + ",12z") + "?hl=en");
    }

    /** Only Google's own secure pages, and nothing that would leave the app. */
    static boolean allowed(Uri u) {
        String h = u.getHost();
        return "https".equals(u.getScheme()) && h != null
                && (h.equals("goo.gl") || h.endsWith(".goo.gl") || h.matches("(.+\\.)?google\\.(com|co\\.in)"));
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setFitsSystemWindows(true);
        page.setBackgroundColor(NAVY);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);

        TextView help = new TextView(this);
        help.setText("Search, then tap your place");
        help.setTextColor(0xFFFFFFFF);
        help.setTextSize(18);
        help.setPadding(pad, pad, pad, pad);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(help, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView other = new TextView(this);
        other.setText("Other map");
        other.setTextColor(YELLOW);
        other.setTextSize(16);
        other.setPadding(pad, pad, pad, pad);
        other.setOnClickListener(v -> { setResult(OTHER); finish(); });
        top.addView(other);
        page.addView(top);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true); // Google Maps does not work without it
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setGeolocationEnabled(true);
        web.setWebChromeClient(new WebChromeClient() { // Google's own "my location" button
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback answer) {
                answer.invoke(origin, allowed(Uri.parse(origin))
                        && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED, false);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) { setResult(OTHER); finish(); }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (allowed(u)) return false;
                if ("intent".equals(u.getScheme())) { // "open in the Maps app": use the web page it offers instead
                    try {
                        String page = Intent.parseUri(u.toString(), Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url");
                        if (page != null && allowed(Uri.parse(page))) v.loadUrl(page);
                    } catch (java.net.URISyntaxException ignored) { }
                }
                return true;
            }
            @Override public void doUpdateVisitedHistory(WebView v, String url, boolean reload) { look(url); }
            @Override public void onPageFinished(WebView v, String url) { look(url); }
        });
        page.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        Button use = new Button(this);
        use.setText("Use this place");
        use.setAllCaps(false);
        use.setTextSize(18);
        use.setGravity(Gravity.CENTER);
        use.setTextColor(NAVY);
        use.setBackgroundColor(YELLOW);
        use.setOnClickListener(v -> {
            if (!MapLink.isPlace(web.getUrl()) || !done(web.getUrl(), false)) Toast.makeText(this, "Tap a place on the map first", Toast.LENGTH_LONG).show();
        });
        page.addView(use, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, pad * 7 / 2));
        setContentView(page);

        Uri first = getIntent().getData();
        if (first == null || !allowed(first)) finish();
        else web.loadUrl(first.toString());
    }

    /** The address bar names the exact place, sometimes a moment after the page opens. */
    private void look(String url) {
        if (!MapLink.isPlace(url) || done(url, true)) return;
        wait.removeCallbacksAndMessages(null);
        wait.postDelayed(() -> done(web.getUrl(), false), 3000);
    }

    private boolean done(String url, boolean exactOnly) {
        double[] at = url == null || isFinishing() ? null : exactOnly ? MapLink.pin(url) : MapLink.position(url);
        if (at == null) return false;
        setResult(RESULT_OK, new Intent().putExtra("name", MapLink.name(url)).putExtra("lat", at[0]).putExtra("lon", at[1])
                .putExtra("unsure", MapLink.pin(url) == null));
        finish();
        return true;
    }

    @Override public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        wait.removeCallbacksAndMessages(null);
        web.destroy();
        super.onDestroy();
    }
}
