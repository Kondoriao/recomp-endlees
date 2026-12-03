package id.rpgplayer;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

/** Daftar game: tambah folder game, jalankan, atau hapus dari daftar. */
public class MainActivity extends Activity {
    private static final int REQ_TREE = 1;
    private static final int REQ_PERM = 2;

    private SharedPreferences prefs;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("games", MODE_PRIVATE);

        int pad = dp(16);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("RPG Maker MV Player");
        title.setTextSize(22);
        root.addView(title);

        TextView hint = new TextView(this);
        hint.setText("Pilih folder game yang berisi index.html, atau folder yang punya subfolder www.");
        hint.setPadding(0, dp(8), 0, dp(8));
        root.addView(hint);

        Button add = new Button(this);
        add.setText("Tambah game");
        add.setOnClickListener(v -> pickFolder());
        root.addView(add);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);

        ensureStoragePermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void ensureStoragePermission() {
        if (Build.VERSION.SDK_INT >= 30) {
            if (!Environment.isExternalStorageManager()) {
                new AlertDialog.Builder(this)
                        .setMessage("Aplikasi perlu izin \"Akses semua file\" untuk membaca folder game.")
                        .setPositiveButton("Buka pengaturan", (d, w) -> {
                            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(i);
                        })
                        .setNegativeButton("Nanti", null)
                        .show();
            }
        } else if (checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_PERM);
        }
    }

    private void pickFolder() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), REQ_TREE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_TREE || res != RESULT_OK || data == null || data.getData() == null) return;

        File dir = new File(treeUriToPath(data.getData()));
        File root;
        if (new File(dir, "www/index.html").exists()) {
            root = new File(dir, "www");
        } else if (new File(dir, "index.html").exists()) {
            root = dir;
        } else {
            Toast.makeText(this,
                    "index.html tidak ditemukan. Pastikan izin \"Akses semua file\" aktif dan folder berisi index.html atau www/index.html.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        JSONArray arr = load();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject g = arr.optJSONObject(i);
            if (g != null && root.getAbsolutePath().equals(g.optString("root"))) {
                Toast.makeText(this, "Game ini sudah ada di daftar.", Toast.LENGTH_SHORT).show();
                return;
            }
        }

        int id = prefs.getInt("next", 1);
        JSONObject g = new JSONObject();
        try {
            g.put("id", id);
            g.put("name", dir.getName());
            g.put("root", root.getAbsolutePath());
        } catch (JSONException e) {
            return;
        }
        arr.put(g);
        prefs.edit().putString("list", arr.toString()).putInt("next", id + 1).apply();
        refresh();
    }

    /** Ubah URI hasil pilih folder (SAF) jadi path file biasa. */
    private static String treeUriToPath(Uri uri) {
        String docId = DocumentsContract.getTreeDocumentId(uri); // contoh: "primary:Games/Foo"
        String[] parts = docId.split(":", 2);
        String vol = parts[0];
        String rel = parts.length > 1 ? parts[1] : "";
        String base = vol.equalsIgnoreCase("primary")
                ? Environment.getExternalStorageDirectory().getAbsolutePath()
                : "/storage/" + vol;
        return rel.isEmpty() ? base : base + "/" + rel;
    }

    private JSONArray load() {
        try {
            return new JSONArray(prefs.getString("list", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private void refresh() {
        list.removeAllViews();
        JSONArray arr = load();
        for (int i = 0; i < arr.length(); i++) {
            final JSONObject g = arr.optJSONObject(i);
            if (g == null) continue;
            final int idx = i;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);

            Button play = new Button(this);
            play.setText(g.optString("name"));
            play.setAllCaps(false);
            play.setOnClickListener(v -> launch(g));
            row.addView(play, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button del = new Button(this);
            del.setText("Hapus");
            del.setOnClickListener(v -> confirmRemove(idx));
            row.addView(del);

            list.addView(row);
        }
    }

    private void confirmRemove(final int idx) {
        new AlertDialog.Builder(this)
                .setMessage("Hapus dari daftar? File game tidak ikut terhapus.")
                .setPositiveButton("Hapus", (d, w) -> {
                    JSONArray arr = load();
                    arr.remove(idx);
                    prefs.edit().putString("list", arr.toString()).apply();
                    refresh();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void launch(JSONObject g) {
        File root = new File(g.optString("root"));
        if (!new File(root, "index.html").exists()) {
            Toast.makeText(this, "Folder game tidak bisa dibaca atau sudah dipindah.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(this, GameActivity.class);
        i.putExtra("root", root.getAbsolutePath());
        i.putExtra("id", g.optInt("id"));
        i.putExtra("name", g.optString("name"));
        startActivity(i);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}
