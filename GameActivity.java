package id.rpgplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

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
 * Menjalankan game RPG Maker MV di WebView dengan kontrol layar (analog + tombol).
 * File game dibaca langsung dari folder game lewat shouldInterceptRequest.
 */
public class GameActivity extends Activity {
    private static final String HOST = "game.rpgplayer.local";

    private interface KeySink {
        void key(int code, boolean down);
    }

    private SharedPreferences prefs;
    private WebView web;
    private File root;
    private String rootCanonical;
    private FrameLayout controls;
    private Joystick joystick;
    private boolean controlsOn;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("player", MODE_PRIVATE);

        String rootPath = prefs.getString("root", null);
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
                if (!HOST.equals(u.getHost())) return notFound();
                return serve(u, req.getRequestHeaders());
            }
        });

        FrameLayout frame = new FrameLayout(this);
        frame.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        buildControls(frame);
        setContentView(frame);
        setControls(prefs.getBoolean("controls", true), false);

        web.requestFocus();
        web.loadUrl("https://" + HOST + "/index.html");
    }

    // ---------------------------------------------------------------- kontrol layar

    private void buildControls(FrameLayout frame) {
        final KeySink sink = (code, down) -> sendKey(code, down);

        controls = new FrameLayout(this);
        controls.setMotionEventSplittingEnabled(true);
        frame.addView(controls, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        joystick = new Joystick(this, sink);
        FrameLayout.LayoutParams jp = new FrameLayout.LayoutParams(
                dp(this, 150), dp(this, 150), Gravity.BOTTOM | Gravity.START);
        jp.leftMargin = dp(this, 24);
        jp.bottomMargin = dp(this, 24);
        controls.addView(joystick, jp);

        // posisi: ukuran, jarak dari kanan, jarak dari bawah (dp)
        addPad("A", KeyEvent.KEYCODE_ENTER, 76, 28, 56, sink);
        addPad("B", KeyEvent.KEYCODE_ESCAPE, 62, 112, 28, sink);
        addPad("Dash", KeyEvent.KEYCODE_SHIFT_LEFT, 56, 28, 144, sink);
        addPad("Q", KeyEvent.KEYCODE_Q, 44, 112, 100, sink);
        addPad("W", KeyEvent.KEYCODE_W, 44, 172, 40, sink);

        TextView toggle = new TextView(this);
        toggle.setText("UI");
        toggle.setTextColor(Color.WHITE);
        toggle.setTextSize(12);
        toggle.setGravity(Gravity.CENTER);
        toggle.setBackgroundColor(0x55000000);
        toggle.setAlpha(0.7f);
        toggle.setOnClickListener(v -> setControls(!controlsOn, true));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(
                dp(this, 40), dp(this, 28), Gravity.TOP | Gravity.END);
        tp.topMargin = dp(this, 6);
        tp.rightMargin = dp(this, 6);
        frame.addView(toggle, tp);
    }

    private void addPad(String label, int code, int sizeDp, int rightDp, int bottomDp, KeySink sink) {
        PadButton b = new PadButton(this, label, code, sink);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(this, sizeDp), dp(this, sizeDp), Gravity.BOTTOM | Gravity.END);
        lp.rightMargin = dp(this, rightDp);
        lp.bottomMargin = dp(this, bottomDp);
        controls.addView(b, lp);
    }

    private void setControls(boolean on, boolean save) {
        controlsOn = on;
        controls.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on && joystick != null) joystick.release();
        if (save) prefs.edit().putBoolean("controls", on).apply();
    }

    private void sendKey(int code, boolean down) {
        if (web == null) return;
        long t = SystemClock.uptimeMillis();
        web.dispatchKeyEvent(new KeyEvent(t, t,
                down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code, 0));
    }

    private static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    /** Analog virtual: digeser = tombol panah (4 arah). */
    private static class Joystick extends View {
        private final KeySink sink;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float kx;
        private float ky;
        private boolean active;
        private int cur;

        Joystick(Context c, KeySink sink) {
            super(c);
            this.sink = sink;
            fill.setColor(0x33000000);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(c, 2));
            ring.setColor(0x99FFFFFF);
            knob.setColor(0x99FFFFFF);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 4;
            cv.drawCircle(cx, cy, r, fill);
            cv.drawCircle(cx, cy, r, ring);
            cv.drawCircle(active ? kx : cx, active ? ky : cy, r * 0.38f, knob);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getX() - cx;
                    float dy = e.getY() - cy;
                    float dist = (float) Math.hypot(dx, dy);
                    float max = r * 0.6f;
                    if (dist > max) {
                        dx = dx / dist * max;
                        dy = dy / dist * max;
                    }
                    kx = cx + dx;
                    ky = cy + dy;
                    active = true;
                    int dir = 0;
                    if (dist > r * 0.22f) {
                        if (Math.abs(dx) > Math.abs(dy)) {
                            dir = dx > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
                        } else {
                            dir = dy > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP;
                        }
                    }
                    setDir(dir);
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    release();
                    return true;
                default:
                    return true;
            }
        }

        void release() {
            active = false;
            setDir(0);
            invalidate();
        }

        private void setDir(int dir) {
            if (dir == cur) return;
            if (cur != 0) sink.key(cur, false);
            if (dir != 0) sink.key(dir, true);
            cur = dir;
        }
    }

    /** Tombol bulat di layar: ditekan = tombol keyboard ditahan. */
    private static class PadButton extends View {
        private final KeySink sink;
        private final int code;
        private final String label;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean pressed;

        PadButton(Context c, String label, int code, KeySink sink) {
            super(c);
            this.label = label;
            this.code = code;
            this.sink = sink;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(c, 2));
            ring.setColor(0x99FFFFFF);
            text.setTextAlign(Paint.Align.CENTER);
            text.setFakeBoldText(true);
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 2;
            fill.setColor(pressed ? 0xAAFFFFFF : 0x44000000);
            cv.drawCircle(cx, cy, r, fill);
            cv.drawCircle(cx, cy, r, ring);
            text.setTextSize(r * (label.length() > 2 ? 0.45f : 0.7f));
            text.setColor(pressed ? Color.BLACK : Color.WHITE);
            cv.drawText(label, cx, cy - (text.ascent() + text.descent()) / 2f, text);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!pressed) {
                        pressed = true;
                        sink.key(code, true);
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (pressed) {
                        pressed = false;
                        sink.key(code, false);
                        invalidate();
                    }
                    return true;
                default:
                    return true;
            }
        }
    }

    // ---------------------------------------------------------------- file server

    private WebResourceResponse serve(Uri u, Map<String, String> reqHeaders) {
        try {
            String rel = u.getPath();
            if (rel == null || rel.isEmpty() || rel.equals("/")) rel = "/index.html";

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

    /** Baca header Range ("bytes=a-b"). Hasil {start, end}, atau null kalau tidak ada/tidak valid. */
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

    // ---------------------------------------------------------------- tombol Back & lifecycle

    /** Back = Escape (menu/batal). Tahan Back = keluar dari game. */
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
            sendKey(KeyEvent.KEYCODE_ESCAPE, true);
            sendKey(KeyEvent.KEYCODE_ESCAPE, false);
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
        if (joystick != null) joystick.release();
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
