package io.github.maxhayim.adblocking;

import org.json.JSONException;
import org.json.JSONObject;

import android.util.Base64;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Klien HTTP untuk Pi-hole v6, Pi-hole v5, dan AdGuard Home.
 *
 * Ditulis dari dokumentasi API publik:
 * - Pi-hole v6: https://docs.pi-hole.net/api/ (auth POST /api/auth,
 *   GET /api/stats/summary, GET/POST /api/dns/blocking)
 * - Pi-hole v5: /admin/api.php (summaryRaw, disable, enable)
 * - AdGuard Home: https://github.com/AdguardTeam/AdGuardHome/tree/master/openapi
 *   (GET /control/stats, GET /control/status, POST /control/protection)
 *
 * Tanpa dependensi eksternal: HttpURLConnection + org.json bawaan Android.
 * Semua pemanggilan jaringan harus dari thread latar, bukan thread UI.
 */
final class BlockerApi {

    /** Jeda blocking selama 5 menit. */
    static final int PAUSE_SECONDS = 300;

    enum Kind { PIHOLE, ADGUARD }

    /** Angka hari ini dan apakah blocking sedang aktif. */
    static final class Stats {
        final long queries;
        final long blocked;
        final double percent;
        final boolean enabled;

        Stats(long queries, long blocked, double percent, boolean enabled) {
            this.queries = queries;
            this.blocked = blocked;
            this.percent = percent;
            this.enabled = enabled;
        }
    }

    /** HTTP gagal: kode status dan pesan yang bisa ditampilkan. */
    static final class ApiException extends Exception {
        final int code;

        ApiException(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;

    private BlockerApi() {
    }

    // ------------------------------------------------------------------ umum

    /** Ambil statistik + status dari server yang dikonfigurasi. */
    static Stats fetch(ConfigStore.Config cfg) throws IOException, JSONException, ApiException {
        if (cfg.kind == Kind.ADGUARD) {
            return adguardFetch(cfg);
        }
        return piholeFetch(cfg);
    }

    /** Jeda (pause=true, 5 menit) atau lanjutkan (pause=false) blocking. */
    static void setBlocking(ConfigStore.Config cfg, boolean pause)
            throws IOException, JSONException, ApiException {
        if (cfg.kind == Kind.ADGUARD) {
            adguardSetBlocking(cfg, pause);
            return;
        }
        piholeSetBlocking(cfg, pause);
    }

    // ------------------------------------------------------------------ Pi-hole

    private static Stats piholeFetch(ConfigStore.Config cfg)
            throws IOException, JSONException, ApiException {
        // Coba v6 dulu; kalau server menjawab 404 di endpoint v6, itu v5.
        try {
            String sid = piholeLogin(cfg);
            Resp summary = httpGet(cfg.url + "/api/stats/summary", sid, null);
            if (summary.code == 404) {
                return pihole5Fetch(cfg);
            }
            requireOk(summary, Kind.PIHOLE);
            Resp blocking = httpGet(cfg.url + "/api/dns/blocking", sid, null);
            requireOk(blocking, Kind.PIHOLE);
            return pihole6Stats(summary.body, blocking.body);
        } catch (ApiException e) {
            if (e.code == 404) {
                return pihole5Fetch(cfg);
            }
            throw e;
        }
    }

    private static void piholeSetBlocking(ConfigStore.Config cfg, boolean pause)
            throws IOException, JSONException, ApiException {
        try {
            String sid = piholeLogin(cfg);
            String body = "{\"blocking\":" + !pause
                    + ",\"timer\":" + (pause ? PAUSE_SECONDS : "null") + "}";
            Resp r = httpPost(cfg.url + "/api/dns/blocking", body, sid, null);
            if (r.code == 404) {
                pihole5SetBlocking(cfg, pause);
                return;
            }
            requireOk(r, Kind.PIHOLE);
        } catch (ApiException e) {
            if (e.code == 404) {
                pihole5SetBlocking(cfg, pause);
                return;
            }
            throw e;
        }
    }

    /** POST /api/auth -> session id ("" bila Pi-hole tanpa password). */
    private static String piholeLogin(ConfigStore.Config cfg)
            throws IOException, JSONException, ApiException {
        String body = "{\"password\":" + JSONObject.quote(cfg.password == null ? "" : cfg.password) + "}";
        Resp r = httpPost(cfg.url + "/api/auth", body, null, null);
        if (r.code == 404) {
            throw new ApiException(404, "Bukan Pi-hole v6.");
        }
        requireOk(r, Kind.PIHOLE);
        JSONObject session = new JSONObject(r.body).optJSONObject("session");
        if (session == null || !session.optBoolean("valid", false)) {
            throw new ApiException(401, "Pi-hole menolak password.");
        }
        String sid = session.optString("sid", "");
        return "null".equals(sid) ? "" : sid;
    }

    private static Stats pihole6Stats(String summary, String blocking) throws JSONException {
        JSONObject q = new JSONObject(summary).getJSONObject("queries");
        long total = q.optLong("total", 0);
        long blocked = q.optLong("blocked", 0);
        double pct = q.has("percent_blocked")
                ? q.optDouble("percent_blocked", 0)
                : percent(blocked, total);
        boolean on = blockingValue(new JSONObject(blocking).opt("blocking"));
        return new Stats(total, blocked, pct, on);
    }

    /** Nilai "blocking" di v6 bisa boolean (true/false) atau string ("enabled"). */
    private static boolean blockingValue(Object v) {
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        return "enabled".equals(String.valueOf(v));
    }

    private static Stats pihole5Fetch(ConfigStore.Config cfg)
            throws IOException, JSONException, ApiException {
        String url = cfg.url + "/admin/api.php?summaryRaw&auth=" + urlEncode(cfg.password);
        Resp r = httpGet(url, null, null);
        requireOk(r, Kind.PIHOLE);
        JSONObject o = new JSONObject(r.body);
        if (!o.has("dns_queries_today")) {
            throw new JSONException("Bukan ringkasan Pi-hole v5 (token API salah?)");
        }
        long total = o.optLong("dns_queries_today", 0);
        long blocked = o.optLong("ads_blocked_today", 0);
        double pct = o.optDouble("ads_percentage_today", percent(blocked, total));
        boolean on = "enabled".equals(o.optString("status", ""));
        return new Stats(total, blocked, pct, on);
    }

    private static void pihole5SetBlocking(ConfigStore.Config cfg, boolean pause)
            throws IOException, JSONException, ApiException {
        String action = pause ? "disable=" + PAUSE_SECONDS : "enable";
        String url = cfg.url + "/admin/api.php?" + action + "&auth=" + urlEncode(cfg.password);
        requireOk(httpGet(url, null, null), Kind.PIHOLE);
    }

    // ------------------------------------------------------------------ AdGuard Home

    private static Stats adguardFetch(ConfigStore.Config cfg)
            throws IOException, JSONException, ApiException {
        String auth = basicAuth(cfg.user, cfg.password);
        Resp stats = httpGet(cfg.url + "/control/stats", null, auth);
        requireOk(stats, Kind.ADGUARD);
        Resp status = httpGet(cfg.url + "/control/status", null, auth);
        requireOk(status, Kind.ADGUARD);
        JSONObject s = new JSONObject(stats.body);
        long total = s.optLong("num_dns_queries", 0);
        long blocked = s.optLong("num_blocked_filtering", 0);
        boolean on = new JSONObject(status.body).optBoolean("protection_enabled", false);
        return new Stats(total, blocked, percent(blocked, total), on);
    }

    private static void adguardSetBlocking(ConfigStore.Config cfg, boolean pause)
            throws IOException, JSONException, ApiException {
        String body = "{\"enabled\":" + !pause
                + (pause ? ",\"duration\":" + (PAUSE_SECONDS * 1000L) : "") + "}";
        Resp r = httpPost(cfg.url + "/control/protection", body, null,
                basicAuth(cfg.user, cfg.password));
        requireOk(r, Kind.ADGUARD);
    }

    // ------------------------------------------------------------------ HTTP

    private static final class Resp {
        final int code;
        final String body;

        Resp(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static Resp httpGet(String url, String sid, String auth)
            throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setRequestMethod("GET");
            addAuth(c, sid, auth);
            return read(c);
        } finally {
            c.disconnect();
        }
    }

    private static Resp httpPost(String url, String jsonBody, String sid, String auth)
            throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            addAuth(c, sid, auth);
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = c.getOutputStream()) {
                out.write(bytes);
            }
            return read(c);
        } finally {
            c.disconnect();
        }
    }

    /** Sid Pi-hole v6 dikirim sebagai header X-FTL-SID dan cookie sid. */
    private static void addAuth(HttpURLConnection c, String sid, String auth) {
        if (sid != null && !sid.isEmpty()) {
            c.setRequestProperty("X-FTL-SID", sid);
            c.setRequestProperty("Cookie", "sid=" + sid);
        }
        if (auth != null && !auth.isEmpty()) {
            c.setRequestProperty("Authorization", auth);
        }
    }

    private static Resp read(HttpURLConnection c) throws IOException {
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        StringBuilder sb = new StringBuilder();
        if (in != null) {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
        }
        return new Resp(code, sb.toString());
    }

    private static void requireOk(Resp r, Kind kind) throws ApiException {
        if (r.code >= 200 && r.code < 300) {
            return;
        }
        throw new ApiException(r.code, problem(r.code, kind));
    }

    private static String basicAuth(String user, String password) {
        String raw = (user == null ? "" : user) + ":" + (password == null ? "" : password);
        return "Basic " + Base64.encodeToString(
                raw.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String urlEncode(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ teks

    static double percent(long part, long total) {
        return total <= 0 ? 0 : part * 100.0 / total;
    }

    static String count(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    static String pct(double p) {
        return String.format(Locale.ROOT, "%.1f %%", p);
    }

    /** Pesan galat yang bisa langsung ditampilkan di TV. */
    static String problem(int code, Kind kind) {
        if (code == 401 || code == 403) {
            return kind == Kind.ADGUARD
                    ? "AdGuard Home menolak username atau password."
                    : "Pi-hole menolak password (pakai app password bila login dua faktor aktif).";
        }
        if (code == 404) {
            return "Alamat itu menjawab, tapi bukan "
                    + (kind == Kind.ADGUARD ? "AdGuard Home." : "Pi-hole.");
        }
        if (code <= 0) {
            return "Server tidak bisa dijangkau dari alamat itu.";
        }
        return "Server menjawab dengan galat " + code + ".";
    }
}
