package id.rpgplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Halaman utama. Game di-install (disalin) ke penyimpanan aplikasi dari file ZIP
 * atau dari folder, jadi tidak perlu izin akses semua file.
 */
public class MainActivity extends Activity {
    private static final int REQ_ZIP = 1;
    private static final int REQ_TREE = 2;

    private SharedPreferences prefs;
    private ImageView iconView;
    private TextView titleView;
    private TextView statusView;
    private Button playBtn;
    private Button zipBtn;
    private Button folderBtn;
    private Button delBtn;

    private AlertDialog progressDialog;
    private TextView progressText;
    private int copied;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("player", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);

        iconView = new ImageView(this);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(iconView, new LinearLayout.LayoutParams(dp(96), dp(96)));

        titleView = new TextView(this);
        titleView.setTextSize(22);
        titleView.setGravity(Gravity.CENTER);
        titleView.setPadding(0, dp(12), 0, dp(4));
        root.addView(titleView);

        statusView = new TextView(this);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, 0, 0, dp(16));
        root.addView(statusView);

        playBtn = addButton(root, "Mainkan", v -> play());
        zipBtn = addButton(root, "Install dari ZIP", v -> pickZip());
        folderBtn = addButton(root, "Install dari folder", v -> pickFolder());
        delBtn = addButton(root, "Hapus game", v -> confirmDelete());

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (progressDialog == null) refresh();
    }

    private Button addButton(LinearLayout parent, String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(l);
        parent.addView(b, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private File gameDir() {
        return new File(getFilesDir(), "game");
    }

    private void refresh() {
        String rootPath = prefs.getString("root", null);
        File root = rootPath == null ? null : new File(rootPath);
        boolean ok = root != null && new File(root, "index.html").isFile();

        if (ok) {
            titleView.setText(readTitle(root));
            Bitmap bm = BitmapFactory.decodeFile(new File(root, "icon/icon.png").getPath());
            if (bm != null) {
                iconView.setImageBitmap(bm);
            } else {
                iconView.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
            }
            statusView.setText("Game terpasang.");
        } else {
            titleView.setText("Belum ada game");
            iconView.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
            statusView.setText("Install game dari ZIP atau folder. Isinya harus ada index.html dan folder js (boleh di dalam subfolder www).");
        }
        playBtn.setEnabled(ok);
        delBtn.setEnabled(ok);
        zipBtn.setEnabled(true);
        folderBtn.setEnabled(true);
    }

    private static String readTitle(File root) {
        try (FileInputStream in = new FileInputStream(new File(root, "index.html"))) {
            byte[] b = new byte[8192];
            int n = in.read(b);
            String s = new String(b, 0, Math.max(n, 0), StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("<title>(.*?)</title>",
                    Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(s);
            if (m.find()) {
                String t = m.group(1).trim();
                if (!t.isEmpty()) return t;
            }
        } catch (IOException ignored) {
        }
        return "Game";
    }

    private void play() {
        startActivity(new Intent(this, GameActivity.class));
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setMessage("Hapus game dari aplikasi? Data save game tetap tersimpan.")
                .setPositiveButton("Hapus", (d, w) -> {
                    deleteRecursive(gameDir());
                    prefs.edit().remove("root").apply();
                    refresh();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ------------------------------------------------------------------ pilih sumber

    private void pickZip() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/zip", "application/x-zip-compressed", "application/octet-stream"});
        startActivityForResult(i, REQ_ZIP);
    }

    private void pickFolder() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_TREE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        if (req == REQ_ZIP) importZip(data.getData());
        else if (req == REQ_TREE) importTree(data.getData());
    }

    // ------------------------------------------------------------------ import

    private File newTmp() {
        File tmp = new File(getFilesDir(), "game_new");
        deleteRecursive(tmp);
        tmp.mkdirs();
        return tmp;
    }

    private void importZip(final Uri uri) {
        startImport("Mengekstrak ZIP...");
        new Thread(() -> {
            File tmp = newTmp();
            try (InputStream raw = getContentResolver().openInputStream(uri)) {
                if (raw == null) throw new IOException("Tidak bisa membuka file ZIP.");
                ZipInputStream zin = new ZipInputStream(new BufferedInputStream(raw), StandardCharsets.UTF_8);
                String tmpCanon = tmp.getCanonicalPath();
                byte[] buf = new byte[65536];
                ZipEntry ze;
                while ((ze = zin.getNextEntry()) != null) {
                    String name = ze.getName().replace('\\', '/');
                    File out = new File(tmp, name);
                    String canon = out.getCanonicalPath();
                    if (!canon.startsWith(tmpCanon + File.separator)) continue; // cegah zip-slip
                    if (ze.isDirectory()) {
                        out.mkdirs();
                        continue;
                    }
                    File parent = out.getParentFile();
                    if (parent != null) parent.mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zin.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                    tick("Mengekstrak ZIP... ");
                }
                finishInstall(tmp);
            } catch (Exception ex) {
                fail(ex, tmp);
            }
        }).start();
    }

    private void importTree(final Uri tree) {
        startImport("Mencari game di folder...");
        new Thread(() -> {
            File tmp = newTmp();
            try {
                String treeId = DocumentsContract.getTreeDocumentId(tree);
                String rootId = findRootDoc(tree, treeId, 3);
                if (rootId == null) {
                    throw new IOException("index.html dan folder js tidak ditemukan di folder itu.");
                }
                copyDir(tree, rootId, tmp);
                finishInstall(tmp);
            } catch (Exception ex) {
                fail(ex, tmp);
            }
        }).start();
    }

    /** Cari folder (di dalam pohon SAF) yang punya index.html dan folder js. */
    private String findRootDoc(Uri tree, String docId, int depth) {
        List<String[]> kids = children(tree, docId);
        boolean hasIndex = false;
        boolean hasJs = false;
        for (String[] k : kids) {
            boolean dir = Document.MIME_TYPE_DIR.equals(k[2]);
            if (!dir && k[1].equalsIgnoreCase("index.html")) hasIndex = true;
            if (dir && k[1].equalsIgnoreCase("js")) hasJs = true;
        }
        if (hasIndex && hasJs) return docId;
        if (depth == 0) return null;
        for (String[] k : kids) { // utamakan www
            if (Document.MIME_TYPE_DIR.equals(k[2]) && k[1].equalsIgnoreCase("www")) {
                String r = findRootDoc(tree, k[0], depth - 1);
                if (r != null) return r;
            }
        }
        for (String[] k : kids) {
            if (Document.MIME_TYPE_DIR.equals(k[2])) {
                String r = findRootDoc(tree, k[0], depth - 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    /** Daftar isi folder: tiap item {id, nama, mime}. */
    private List<String[]> children(Uri tree, String parentId) {
        List<String[]> out = new ArrayList<>();
        Uri u = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        try (Cursor c = getContentResolver().query(u, new String[]{
                Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE},
                null, null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    out.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
                }
            }
        }
        return out;
    }

    private void copyDir(Uri tree, String docId, File dest) throws IOException {
        dest.mkdirs();
        for (String[] k : children(tree, docId)) {
            File out = new File(dest, k[1].replace('/', '_'));
            if (Document.MIME_TYPE_DIR.equals(k[2])) {
                copyDir(tree, k[0], out);
            } else {
                copyFile(tree, k[0], out);
            }
        }
    }

    private void copyFile(Uri tree, String docId, File out) throws IOException {
        Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        try (InputStream in = getContentResolver().openInputStream(u);
             FileOutputStream fos = new FileOutputStream(out)) {
            if (in == null) throw new IOException("Tidak bisa membaca " + out.getName());
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) fos.write(buf, 0, n);
        }
        tick("Menyalin folder... ");
    }

    private void finishInstall(File tmp) throws IOException {
        File r = findRoot(tmp, 4);
        if (r == null) {
            throw new IOException("Game RPG Maker MV tidak ditemukan (butuh index.html dan folder js).");
        }
        File game = gameDir();
        deleteRecursive(game);
        if (!r.renameTo(game)) throw new IOException("Gagal memindahkan game ke penyimpanan aplikasi.");
        deleteRecursive(tmp);
        prefs.edit().putString("root", game.getAbsolutePath()).apply();
        endImport(null);
    }

    private static File findRoot(File dir, int depth) {
        if (new File(dir, "index.html").isFile() && new File(dir, "js").isDirectory()) return dir;
        if (depth == 0) return null;
        File[] kids = dir.listFiles();
        if (kids == null) return null;
        for (File k : kids) {
            if (k.isDirectory() && k.getName().equalsIgnoreCase("www")) {
                File r = findRoot(k, depth - 1);
                if (r != null) return r;
            }
        }
        for (File k : kids) {
            if (k.isDirectory()) {
                File r = findRoot(k, depth - 1);
                if (r != null) return r;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ dialog progres

    private void startImport(String msg) {
        copied = 0;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(24), dp(20), dp(24), dp(20));
        box.addView(new ProgressBar(this));
        progressText = new TextView(this);
        progressText.setText(msg);
        progressText.setPadding(dp(16), 0, 0, 0);
        box.addView(progressText);
        progressDialog = new AlertDialog.Builder(this).setView(box).setCancelable(false).create();
        progressDialog.show();
        playBtn.setEnabled(false);
        zipBtn.setEnabled(false);
        folderBtn.setEnabled(false);
        delBtn.setEnabled(false);
    }

    private void tick(final String prefix) {
        copied++;
        if (copied % 25 != 0) return;
        final int n = copied;
        runOnUiThread(() -> {
            if (progressText != null) progressText.setText(prefix + n + " file");
        });
    }

    private void endImport(final String error) {
        runOnUiThread(() -> {
            if (progressDialog != null) {
                progressDialog.dismiss();
                progressDialog = null;
            }
            refresh();
            if (error != null) {
                new AlertDialog.Builder(this)
                        .setMessage("Gagal install: " + error)
                        .setPositiveButton("OK", null)
                        .show();
            }
        });
    }

    private void fail(Exception ex, File tmp) {
        deleteRecursive(tmp);
        endImport(ex.getMessage() == null ? ex.toString() : ex.getMessage());
    }

    private static void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) {
                for (File k : kids) deleteRecursive(k);
            }
        }
        f.delete();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
