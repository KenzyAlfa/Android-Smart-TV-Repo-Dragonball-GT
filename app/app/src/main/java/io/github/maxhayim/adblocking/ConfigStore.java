package io.github.maxhayim.adblocking;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Konfigurasi server pemblokir (jenis, alamat, login) di penyimpanan
 * pribadi aplikasi (backup mati). Diisi lewat layar Pengaturan, atau
 * sekali lewat config.json yang diletakkan di folder file eksternal
 * aplikasi lalu dihapus setelah dibaca.
 */
final class ConfigStore {

    static final String PUSHED = "config.json";

    /** Satu server pemblokir yang dipakai aplikasi. */
    static final class Config {
        final BlockerApi.Kind kind;
        final String url;
        /** AdGuard Home saja. */
        final String user;
        /** Pi-hole v6: password web/aplikasi. Pi-hole v5: token API. AdGuard: password. */
        final String password;

        Config(BlockerApi.Kind kind, String url, String user, String password) {
            this.kind = kind;
            this.url = url == null ? "" : url;
            this.user = user == null ? "" : user;
            this.password = password == null ? "" : password;
        }

        /** Pi-hole boleh tanpa password; AdGuard selalu butuh login. */
        boolean complete() {
            return !url.isEmpty()
                    && (kind == BlockerApi.Kind.PIHOLE || !user.isEmpty());
        }
    }

    private ConfigStore() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("server", Context.MODE_PRIVATE);
    }

    static Config load(Context c) {
        SharedPreferences p = prefs(c);
        BlockerApi.Kind k;
        try {
            k = BlockerApi.Kind.valueOf(p.getString("kind", "PIHOLE"));
        } catch (IllegalArgumentException e) {
            k = BlockerApi.Kind.PIHOLE;
        }
        return new Config(k, p.getString("url", ""),
                p.getString("user", ""), p.getString("password", ""));
    }

    static void save(Context c, Config cfg) {
        prefs(c).edit()
                .putString("kind", cfg.kind.name())
                .putString("url", normalizeUrl(cfg.url))
                .putString("user", cfg.user.trim())
                .putString("password", cfg.password.trim())
                .apply();
    }

    /**
     * "http://192.168.1.2" dari yang diketik: skema ditambah bila belum ada,
     * garis miring akhir dan "/admin" di ujung dibuang.
     */
    static String normalizeUrl(String typed) {
        if (typed == null) {
            return "";
        }
        String u = typed.trim();
        if (u.isEmpty()) {
            return "";
        }
        if (!u.contains("://")) {
            u = "http://" + u;
        }
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.endsWith("/admin")) {
            u = u.substring(0, u.length() - 6);
        }
        return u;
    }

    static boolean validUrl(String url) {
        return url.matches("https?://[^\\s/?#]+(:[0-9]{1,5})?(/[^\\s?#]*)?");
    }

    /**
     * Membaca config.json yang didorong ({@code {"kind": "pihole"|"adguard",
     * "url", "user", "password"}}) lalu menghapus berkasnya.
     * Mengembalikan true bila berkas ada dan berhasil dibaca.
     */
    static boolean importPushed(Context c) {
        File dir = c.getExternalFilesDir(null);
        File f = dir == null ? null : new File(dir, PUSHED);
        if (f == null || !f.isFile()) {
            return false;
        }
        try {
            JSONObject o = new JSONObject(
                    new String(readAllBytes(f), StandardCharsets.UTF_8));
            BlockerApi.Kind k = "adguard".equalsIgnoreCase(o.optString("kind"))
                    ? BlockerApi.Kind.ADGUARD : BlockerApi.Kind.PIHOLE;
            Config current = load(c);
            Config next = new Config(
                    o.has("kind") ? k : current.kind,
                    o.has("url") ? o.optString("url") : current.url,
                    o.has("user") ? o.optString("user") : current.user,
                    o.has("password") ? o.optString("password") : current.password);
            save(c, next);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    /** Baca seluruh isi berkas (tanpa java.nio.file, agar jalan di API 21). */
    private static byte[] readAllBytes(File f) throws IOException {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
