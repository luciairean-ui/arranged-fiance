package app.lomwong;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;

/** Shows the bundled page (assets/www) and gives it the phone's notifications. */
public class MainActivity extends Activity {
    // Reserved by Android for bundled assets; never reaches the network.
    static final String HOST = "appassets.androidplatform.net", HOME = "https://" + HOST + "/social/index.html";
    static volatile boolean visible;
    private volatile boolean asking;
    private WebView web;
    private ValueCallback<Uri[]> picking;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27 && getResources().getBoolean(R.bool.light)) {
            View d = getWindow().getDecorView();
            d.setSystemUiVisibility(d.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
        web = new WebView(this);
        web.setBackgroundColor(getColor(R.color.bg));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "Native");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());
        setContentView(web);
        web.loadUrl(HOME + hash(getIntent()));
        if (!granted() && !getPreferences(0).getBoolean("asked", false)) ask();
    }

    private static String hash(Intent i) {
        String h = i == null ? null : i.getStringExtra("hash");
        return h != null && h.matches("#/(dm|p)/\\w+") ? h : "";
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String h = hash(i);
        if (!h.isEmpty()) web.evaluateJavascript("location.hash='" + h + "'", null);
    }
    @Override protected void onResume() { super.onResume(); visible = true; Alarm.clear(this);
        if (asking) { asking = false; web.evaluateJavascript("window.onNotify&&onNotify()", null); }
    }
    @Override protected void onPause() { visible = false; super.onPause(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
    // Leave the page alive in the background, so an answer already on its way still arrives.
    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else moveTaskToBack(true); }

    private boolean granted() { return Alarm.manager(this).areNotificationsEnabled(); }
    private void ask() {
        boolean asked = getPreferences(0).getBoolean("asked", false);
        getPreferences(0).edit().putBoolean("asked", true).apply();
        if (Build.VERSION.SDK_INT >= 33 && !granted() && (!asked || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)))
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        else if (asked) {
            asking = true;
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }
    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        web.evaluateJavascript("window.onNotify&&onNotify()", null);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != 2 || picking == null) return;
        Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        picking.onReceiveValue(u == null ? null : new Uri[]{u});
        picking = null;
    }

    private class Bridge {
        @JavascriptInterface public String state() {
            return "{\"notify\":" + granted() + ",\"exact\":" + Alarm.exact(MainActivity.this) + ",\"battery\":" + getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()) + "}";
        }
        @JavascriptInterface public void askExact() { if (Build.VERSION.SDK_INT >= 31) open(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM); }
        @JavascriptInterface public void askBattery() { open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS); }
        @JavascriptInterface public void test() { Alarm.test(getApplicationContext()); }
        /** Holds the process awake for the minute or so Android allows after leaving, so a reply being written can arrive. */
        @JavascriptInterface public void keepAlive(boolean on) {
            Intent i = new Intent(MainActivity.this, Keep.class);
            try { if (on) startService(i); else stopService(i); } catch (IllegalStateException e) { /* already in the background */ }
        }
        private void open(String action) {
            asking = true;
            try { startActivity(new Intent(action, Uri.parse("package:" + getPackageName()))); }
            catch (RuntimeException e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        }
        @JavascriptInterface public void askNotify() { runOnUiThread(new Runnable() { public void run() { ask(); } }); }
        @JavascriptInterface public void schedule(String list) { Alarm.schedule(getApplicationContext(), list); }
        @JavascriptInterface public void show(String note) { if (!visible) Alarm.show(getApplicationContext(), note); }
    }

    private class Chrome extends WebChromeClient {
        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
            if (picking != null) picking.onReceiveValue(null);
            picking = cb;
            try { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), 2); }
            catch (RuntimeException e) { picking = null; return false; }
            return true;
        }
    }

    private class Client extends WebViewClient {
        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
            if (HOST.equals(r.getUrl().getHost())) return false;
            try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (RuntimeException e) { /* no browser */ }
            return true;
        }
        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
            if (!HOST.equals(r.getUrl().getHost())) return null;
            String path = String.valueOf(r.getUrl().getPath());
            try { return new WebResourceResponse(type(path), path.endsWith(".html") ? "utf-8" : null, getAssets().open("www" + path)); }
            catch (IOException e) {
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
        }
        private String type(String p) {
            return p.endsWith(".html") ? "text/html" : p.endsWith(".webp") ? "image/webp" : p.endsWith(".svg") ? "image/svg+xml" : p.endsWith(".json") ? "application/json" : "application/octet-stream";
        }
    }
}
