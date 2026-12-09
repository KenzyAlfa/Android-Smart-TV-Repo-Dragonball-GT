package io.github.maxhayim.adblocking;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Dashboard utama: statistik pemblokir hari ini, tombol jeda/lanjutkan,
 * dan jalan ke Pengaturan Server serta Wallpaper.
 * Semua jaringan berjalan di thread latar; UI diperbarui di thread utama.
 */
public class MainActivity extends Activity {

    private ImageView bg;
    private TextView tvServer;
    private TextView tvStatus;
    private TextView tvQueries;
    private TextView tvBlocked;
    private TextView tvPercent;
    private TextView tvMessage;
    private Button btnPause;
    private Button btnWallpaper;

    private ConfigStore.Config cfg;
    private BlockerApi.Stats lastStats;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bg = findViewById(R.id.bg);
        tvServer = findViewById(R.id.tv_server);
        tvStatus = findViewById(R.id.tv_status);
        tvQueries = findViewById(R.id.tv_queries);
        tvBlocked = findViewById(R.id.tv_blocked);
        tvPercent = findViewById(R.id.tv_percent);
        tvMessage = findViewById(R.id.tv_message);
        btnPause = findViewById(R.id.btn_pause);

        Button btnRefresh = findViewById(R.id.btn_refresh);
        Button btnConfig = findViewById(R.id.btn_config);
        btnWallpaper = findViewById(R.id.btn_wallpaper);

        btnRefresh.setOnClickListener(v -> refresh());
        btnPause.setOnClickListener(v -> togglePause());
        btnConfig.setOnClickListener(v ->
                startActivity(new Intent(this, ConfigActivity.class)));
        btnWallpaper.setOnClickListener(v ->
                startActivity(new Intent(this, WallpaperActivity.class)));

        btnRefresh.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        WallpaperStore.applyBackground(this, bg);
        cfg = ConfigStore.load(this);
        if (!cfg.complete()) {
            tvServer.setText(getString(R.string.no_server));
            tvStatus.setText("");
            tvQueries.setText("—");
            tvBlocked.setText("—");
            tvPercent.setText("—");
            tvMessage.setText(getString(R.string.hint_setup));
            btnPause.setEnabled(false);
            // Tanpa server, arahkan fokus ke pemilih wallpaper — itu yang
            // paling dicari pengguna saat pertama membuka aplikasi.
            btnWallpaper.requestFocus();
        } else {
            tvServer.setText(cfg.kind == BlockerApi.Kind.ADGUARD
                    ? getString(R.string.server_adguard, cfg.url)
                    : getString(R.string.server_pihole, cfg.url));
            btnPause.setEnabled(true);
            refresh();
        }
    }

    private void refresh() {
        if (cfg == null || !cfg.complete()) {
            return;
        }
        tvMessage.setText(getString(R.string.loading));
        new Thread(() -> {
            try {
                BlockerApi.Stats s = BlockerApi.fetch(cfg);
                runOnUiThread(() -> showStats(s));
            } catch (Exception e) {
                String msg = e instanceof BlockerApi.ApiException
                        ? e.getMessage()
                        : getString(R.string.error_generic, e.getMessage());
                runOnUiThread(() -> tvMessage.setText(msg));
            }
        }).start();
    }

    private void showStats(BlockerApi.Stats s) {
        lastStats = s;
        tvQueries.setText(BlockerApi.count(s.queries));
        tvBlocked.setText(BlockerApi.count(s.blocked));
        tvPercent.setText(BlockerApi.pct(s.percent));
        tvStatus.setText(s.enabled
                ? getString(R.string.status_on)
                : getString(R.string.status_off));
        tvMessage.setText("");
        btnPause.setText(s.enabled
                ? getString(R.string.pause)
                : getString(R.string.resume));
    }

    private void togglePause() {
        if (cfg == null || !cfg.complete() || lastStats == null) {
            return;
        }
        boolean pause = lastStats.enabled;
        btnPause.setEnabled(false);
        tvMessage.setText(getString(R.string.loading));
        new Thread(() -> {
            try {
                BlockerApi.setBlocking(cfg, pause);
                BlockerApi.Stats s = BlockerApi.fetch(cfg);
                runOnUiThread(() -> {
                    showStats(s);
                    Toast.makeText(this, pause
                            ? getString(R.string.toast_paused)
                            : getString(R.string.toast_resumed),
                            Toast.LENGTH_SHORT).show();
                    btnPause.setEnabled(true);
                });
            } catch (Exception e) {
                String msg = e instanceof BlockerApi.ApiException
                        ? e.getMessage()
                        : getString(R.string.error_generic, e.getMessage());
                runOnUiThread(() -> {
                    tvMessage.setText(msg);
                    btnPause.setEnabled(true);
                });
            }
        }).start();
    }
}
