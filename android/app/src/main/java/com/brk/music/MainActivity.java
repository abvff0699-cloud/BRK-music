package com.brk.music;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.View;
import android.webkit.*;
import android.widget.Toast;
import java.io.OutputStream;

public class MainActivity extends Activity {
    static final String SITE = "https://abvff0699-cloud.github.io/BRK-music/";
    private static MainActivity current;
    private WebView web;
    private ValueCallback<Uri[]> picker;
    private OutputStream out;
    private Uri outUri;

    /** Bildirim düğmeleri sayfadaki fonksiyonları buradan çağırır. */
    static void run(final String js) {
        final MainActivity a = current;
        if (a != null) a.runOnUiThread(() -> a.web.evaluateJavascript(js, null));
    }

    /** Arka planda da sesin sürmesi için WebView'i "görünür" tutar. YouTube ayrıca duraklatılır. */
    private static class PlayerWebView extends WebView {
        PlayerWebView(Activity a) { super(a); }
        @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(View.VISIBLE); }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = this;
        web = new PlayerWebView(this);
        web.setBackgroundColor(0xFF0B0B0F);
        web.setFitsSystemWindows(true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Bridge(), "BRKApp");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (!r.isForMainFrame() || r.getUrl().toString().startsWith(SITE)) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, r.getUrl())); } catch (Exception ignored) { }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                String accept = String.join(",", p.getAcceptTypes());
                Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                if (accept.contains("video")) i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"audio/*", "video/*"});
                else if (accept.contains("image")) i.setType("image/*");
                else i.setType("audio/*");
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                try { startActivityForResult(i, 1); } catch (Exception e) { picker = null; return false; }
                return true;
            }
        });
        setContentView(web);
        web.loadUrl(SITE);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 1 || picker == null) return;
        Uri[] uris = null;
        if (res == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                uris = new Uri[data.getClipData().getItemCount()];
                for (int i = 0; i < uris.length; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) uris = new Uri[]{data.getData()};
        }
        picker.onReceiveValue(uris);
        picker = null;
    }

    @Override protected void onStop() {
        super.onStop();
        web.evaluateJavascript("window.brkHidden&&brkHidden()", null);
    }

    @Override public void onBackPressed() {
        web.evaluateJavascript("window.brkBack?brkBack():false", r -> { if (!"true".equals(r)) moveTaskToBack(true); });
    }

    @Override protected void onDestroy() {
        stopService(new Intent(this, PlayerService.class));
        current = null;
        web.destroy();
        super.onDestroy();
    }

    private void toast(String m) { runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_SHORT).show()); }

    class Bridge {
        @JavascriptInterface public void state(String title, String artist, boolean playing) {
            runOnUiThread(() -> {
                Intent i = new Intent(MainActivity.this, PlayerService.class)
                        .putExtra("title", title).putExtra("artist", artist).putExtra("playing", playing);
                try {
                    if (playing) startForegroundService(i); else PlayerService.update(title, artist, false);
                } catch (Exception ignored) { PlayerService.update(title, artist, playing); }
            });
        }
        @JavascriptInterface public void stop() { stopService(new Intent(MainActivity.this, PlayerService.class)); }

        /* İndirilen dosyayı parça parça İndirilenler klasörüne yazar. */
        @JavascriptInterface public synchronized void saveStart(String name, String mime) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name.replaceAll("[\\\\/:*?\"<>|]", ""));
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                outUri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                out = getContentResolver().openOutputStream(outUri);
            } catch (Exception e) { out = null; toast("Dosya kaydedilemedi"); }
        }
        @JavascriptInterface public synchronized void saveChunk(String b64) {
            if (out == null) return;
            try { out.write(Base64.decode(b64, Base64.DEFAULT)); } catch (Exception e) { out = null; toast("Dosya kaydedilemedi"); }
        }
        @JavascriptInterface public synchronized void saveEnd() {
            if (out == null) return;
            try { out.close(); toast("İndirilenler klasörüne kaydedildi"); } catch (Exception e) { toast("Dosya kaydedilemedi"); }
            out = null;
        }
    }
}
