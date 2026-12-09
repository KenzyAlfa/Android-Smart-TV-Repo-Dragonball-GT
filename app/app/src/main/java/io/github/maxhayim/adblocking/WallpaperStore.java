package io.github.maxhayim.adblocking;

import android.app.WallpaperManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.ImageView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Wallpaper tema Dragon Ball GT.
 *
 * Kelima gambar disimpan sebagai teks base64 di aset
 * {@code wallpapers_base64.txt} (satu JSON: nama -> base64) karena
 * berkas biner tidak bisa dikirim lewat GitHub connector. Saat pertama
 * kali dibutuhkan, gambar didekode ke penyimpanan internal
 * ({@code getFilesDir()/wallpapers/<nama>.webp}) dan dipakai dari sana;
 * hasil dekode identik dengan file .webp aslinya.
 *
 * Pilihan tersimpan di SharedPreferences dan langsung diterapkan sebagai
 * background aplikasi. Aplikasi juga mencoba
 * {@link WallpaperManager#setBitmap(Bitmap)} untuk wallpaper perangkat;
 * bila TV memblokirnya, kegagalan ditangkap dan background aplikasi
 * tetap diterapkan.
 */
final class WallpaperStore {

    /** Nama berkas (tanpa ekstensi) + judul yang tampil di pemilih. */
    static final String[] NAMES = {
            "goku_ssj2", "goku_ssj3", "goku_ssj4", "super_vegeta", "vegeta_ssj4"
    };

    static final String[] TITLES = {
            "Son Goku Super Saiya 2",
            "Son Goku Super Saiya 3",
            "Son Goku Super Saiya 4",
            "Super Vegeta",
            "Super Saiya Vegeta 4"
    };

    private static final String ASSET_FILE = "wallpapers_base64.txt";
    private static final String PREFS = "wallpaper";
    private static final String KEY_SELECTED = "selected";

    /** Cache JSON base64 setelah sekali dibaca dari aset. */
    private static JSONObject cachedBlobs;

    private WallpaperStore() {
    }

    static String getSelected(Context c) {
        return prefs(c).getString(KEY_SELECTED, null);
    }

    static void setSelected(Context c, String name) {
        prefs(c).edit().putString(KEY_SELECTED, name).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Berkas hasil dekode untuk satu wallpaper. */
    static File wallpaperFile(Context c, String name) {
        return new File(new File(c.getFilesDir(), "wallpapers"), name + ".webp");
    }

    /**
     * Memastikan gambar sudah didekode ke penyimpanan internal.
     * Mengembalikan berkasnya.
     */
    static File ensureDecoded(Context c, String name) throws IOException, JSONException {
        File out = wallpaperFile(c, name);
        if (out.isFile() && out.length() > 0) {
            return out;
        }
        String blob = blobs(c).optString(name, null);
        if (blob == null || blob.isEmpty()) {
            throw new IOException("Wallpaper tidak ditemukan di aset: " + name);
        }
        byte[] bytes = Base64.decode(blob, Base64.DEFAULT);
        File dir = out.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Tidak bisa membuat folder wallpaper.");
        }
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(bytes);
        }
        return out;
    }

    private static synchronized JSONObject blobs(Context c) throws IOException, JSONException {
        if (cachedBlobs != null) {
            return cachedBlobs;
        }
        StringBuilder sb = new StringBuilder();
        try (InputStream in = c.getAssets().open(ASSET_FILE);
             BufferedReader r = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                sb.append(line);
            }
        }
        cachedBlobs = new JSONObject(sb.toString());
        return cachedBlobs;
    }

    /** Bitmap yang diperkecil secukupnya untuk lebar/tinggi yang diminta. */
    static Bitmap decodeSampled(Context c, String name, int reqWidth, int reqHeight)
            throws IOException, JSONException {
        File f = ensureDecoded(c, name);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight);
        return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
    }

    private static int sampleSize(int w, int h, int reqW, int reqH) {
        int size = 1;
        while (w / size > reqW * 2 && h / size > reqH * 2) {
            size *= 2;
        }
        return size;
    }

    /**
     * Menerapkan wallpaper pilihan sebagai background ImageView.
     * Bila belum ada pilihan, ImageView dibiarkan (background default layout).
     */
    static void applyBackground(Context c, ImageView bg) {
        String selected = getSelected(c);
        if (selected == null) {
            return;
        }
        try {
            int w = c.getResources().getDisplayMetrics().widthPixels;
            int h = c.getResources().getDisplayMetrics().heightPixels;
            Bitmap bmp = decodeSampled(c, selected, w, h);
            if (bmp != null) {
                bg.setImageBitmap(bmp);
            }
        } catch (Exception e) {
            // Background default tetap tampil.
        }
    }

    /**
     * Mencoba menjadikan gambar sebagai wallpaper perangkat.
     * Mengembalikan true bila berhasil; false bila TV memblokirnya
     * (di situlah fallback background aplikasi bekerja).
     */
    static boolean trySetSystemWallpaper(Context c, String name) {
        try {
            Bitmap bmp = decodeSampled(c, name, 1920, 1080);
            if (bmp == null) {
                return false;
            }
            WallpaperManager.getInstance(c).setBitmap(bmp);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
