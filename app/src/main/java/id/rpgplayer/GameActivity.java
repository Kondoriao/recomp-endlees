package id.rpgplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Menjalankan game RPG Maker MV di WebView.
 * File game dibaca langsung dari folder lewat shouldInterceptRequest, jadi tidak perlu
 * server dan tidak perlu menyalin apa pun. Tiap game punya "host" sendiri
 * (g1.rpgplayer.local, g2..., dst) supaya localStorage/save tidak tercampur.
 */
public class GameActivity extends Activity {
    private WebView web;
    private File root;
    private String rootCanonical;
    private String host;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        String rootPath = getIntent().getStringExtra("root");
        if (rootPath == null) {
            finish();
            return;
        }
        root = new File(rootPath);
        try {
            rootCanonical = root.getCanonicalPath();
        } catch (IOException e) {
            rootCanonical = root.getAbsolutePath();
        }
        host = "g" + getIntent().getIntExtra("id", 0) + ".rpgplayer.local";

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!host.equals(u.getHost())) {
                    return notFound();
                }
                return serve(u, req.getRequestHeaders());
            }
        });

        setContentView(web);
        web.requestFocus();
        web.loadUrl("https://" + host + "/index.html");
    }

    // ---------------------------------------------------------------- file server

    private WebResourceResponse serve(Uri u, Map<String, String> reqHeaders) {
        try {
            String rel = u.getPath();
            if (rel == null || rel.equals("/") || rel.isEmpty()) rel = "/index.html";

            File f = new File(root, rel);
            String canon = f.getCanonicalPath();
            boolean inside = canon.equals(rootCanonical) || canon.startsWith(rootCanonical + File.separator);
            if (!inside || !f.isFile()) return notFound();

            long len = f.length();
            String mime = mimeOf(f.getName());
            String enc = (mime.startsWith("text/") || mime.equals("application/javascript")
                    || mime.equals("application/json")) ? "utf-8" : null;

            Map<String, String> h = new HashMap<>();
            h.put("Access-Control-Allow-Origin", "*");
            h.put("Accept-Ranges", "bytes");

            long[] range = parseRange(reqHeaders, len);
            if (range != null) {
                if (range[0] >= len || range[0] > range[1]) {
                    h.put("Content-Range", "bytes */" + len);
                    return new WebResourceResponse(mime, enc, 416, "Range Not Satisfiable", h,
                            new ByteArrayInputStream(new byte[0]));
                }
                long n = range[1] - range[0] + 1;
                FileInputStream in = new FileInputStream(f);
                skipFully(in, range[0]);
                h.put("Content-Range", "bytes " + range[0] + "-" + range[1] + "/" + len);
                h.put("Content-Length", String.valueOf(n));
                return new WebResourceResponse(mime, enc, 206, "Partial Content", h,
                        new LimitedInputStream(in, n));
            }

            h.put("Content-Length", String.valueOf(len));
            return new WebResourceResponse(mime, enc, 200, "OK", h, new FileInputStream(f));
        } catch (IOException e) {
            return notFound();
        }
    }

    /** Baca header Range ("bytes=a-b"). Hasil {start, end} atau null kalau tidak ada/tidak valid. */
    private static long[] parseRange(Map<String, String> headers, long len) {
        String range = null;
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if ("range".equalsIgnoreCase(e.getKey())) range = e.getValue();
        }
        if (range == null || !range.startsWith("bytes=")) return null;
        try {
            String spec = range.substring(6).split(",")[0].trim();
            int dash = spec.indexOf('-');
            if (dash < 0) return null;
            long start;
            long end;
            if (dash == 0) { // "-N" = N byte terakhir
                long n = Long.parseLong(spec.substring(1));
                start = Math.max(0, len - n);
                end = len - 1;
            } else {
                start = Long.parseLong(spec.substring(0, dash));
                String es = spec.substring(dash + 1);
                end = es.isEmpty() ? len - 1 : Math.min(Long.parseLong(es), len - 1);
            }
            return new long[]{start, end};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void skipFully(InputStream in, long n) throws IOException {
        while (n > 0) {
            long s = in.skip(n);
            if (s <= 0) break;
            n -= s;
        }
    }

    private static WebResourceResponse notFound() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found",
                new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeOf(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        switch (ext) {
            case "html": case "htm": return "text/html";
            case "js": return "application/javascript";
            case "json": return "application/json";
            case "css": return "text/css";
            case "txt": return "text/plain";
            case "xml": return "application/xml";
            case "png": return "image/png";
            case "jpg": case "jpeg": return "image/jpeg";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "svg": return "image/svg+xml";
            case "ico": return "image/x-icon";
            case "ogg": return "audio/ogg";
            case "m4a": return "audio/mp4";
            case "mp3": return "audio/mpeg";
            case "wav": return "audio/wav";
            case "webm": return "video/webm";
            case "mp4": return "video/mp4";
            case "ttf": return "font/ttf";
            case "otf": return "font/otf";
            case "woff": return "font/woff";
            case "woff2": return "font/woff2";
            default: return "application/octet-stream";
        }
    }

    private static class LimitedInputStream extends FilterInputStream {
        private long left;

        LimitedInputStream(InputStream in, long limit) {
            super(in);
            left = limit;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) return -1;
            int b = super.read();
            if (b >= 0) left--;
            return b;
        }

        @Override
        public int read(byte[] buf, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = super.read(buf, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }
    }

    // ---------------------------------------------------------------- input & lifecycle

    /** Tombol Back = Escape (buka/tutup menu). Tahan Back = keluar dari game. */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            event.startTracking();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            new AlertDialog.Builder(this)
                    .setMessage("Keluar dari game?")
                    .setPositiveButton("Keluar", (d, w) -> finish())
                    .setNegativeButton("Batal", null)
                    .show();
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.isTracking() && !event.isCanceled()) {
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE));
            web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE));
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) {
            web.onPause();
            web.pauseTimers();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) {
            web.resumeTimers();
            web.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
