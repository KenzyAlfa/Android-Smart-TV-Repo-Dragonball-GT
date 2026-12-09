package io.github.maxhayim.adblocking;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Pengaturan server: jenis (Pi-hole / AdGuard Home), URL, user, password.
 * Bisa juga mengimpor config.json yang diletakkan di folder file
 * eksternal aplikasi — dibaca sekali lalu dihapus.
 */
public class ConfigActivity extends Activity {

    private RadioGroup rgKind;
    private EditText etUrl;
    private EditText etUser;
    private EditText etPassword;
    private TextView tvNote;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_config);

        ImageView bg = findViewById(R.id.bg);
        WallpaperStore.applyBackground(this, bg);

        rgKind = findViewById(R.id.rg_kind);
        etUrl = findViewById(R.id.et_url);
        etUser = findViewById(R.id.et_user);
        etPassword = findViewById(R.id.et_password);
        tvNote = findViewById(R.id.tv_note);
        Button btnSave = findViewById(R.id.btn_save);
        Button btnSkip = findViewById(R.id.btn_skip);
        Button btnImport = findViewById(R.id.btn_import);
        Button btnBack = findViewById(R.id.btn_back);

        ConfigStore.Config loaded = ConfigStore.load(this);
        fill(loaded);
        // Pengaturan server opsional: tanpa server, jelaskan bahwa layar ini
        // bisa dilewati dan arahkan fokus ke Lewati.
        if (!loaded.complete()) {
            tvNote.setText(getString(R.string.config_optional));
            btnSkip.requestFocus();
        } else {
            btnSave.requestFocus();
        }

        rgKind.setOnCheckedChangeListener((group, id) -> updateUserVisibility());
        btnSave.setOnClickListener(v -> save());
        btnSkip.setOnClickListener(v -> finish());
        btnImport.setOnClickListener(v -> importPushed());
        btnBack.setOnClickListener(v -> finish());
    }

    private void fill(ConfigStore.Config cfg) {
        ((RadioButton) findViewById(cfg.kind == BlockerApi.Kind.ADGUARD
                ? R.id.rb_adguard : R.id.rb_pihole)).setChecked(true);
        etUrl.setText(cfg.url);
        etUser.setText(cfg.user);
        etPassword.setText(cfg.password);
        updateUserVisibility();
    }

    /** Kolom user hanya relevan untuk AdGuard Home. */
    private void updateUserVisibility() {
        boolean adguard = rgKind.getCheckedRadioButtonId() == R.id.rb_adguard;
        etUser.setEnabled(adguard);
        etUser.setAlpha(adguard ? 1f : 0.4f);
    }

    private void save() {
        BlockerApi.Kind kind = rgKind.getCheckedRadioButtonId() == R.id.rb_adguard
                ? BlockerApi.Kind.ADGUARD : BlockerApi.Kind.PIHOLE;
        String url = ConfigStore.normalizeUrl(etUrl.getText().toString());
        if (!ConfigStore.validUrl(url)) {
            tvNote.setText(getString(R.string.invalid_url));
            return;
        }
        ConfigStore.Config cfg = new ConfigStore.Config(kind, url,
                etUser.getText().toString(), etPassword.getText().toString());
        ConfigStore.save(this, cfg);
        Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show();
        finish();
    }

    private void importPushed() {
        boolean ok = ConfigStore.importPushed(this);
        if (ok) {
            fill(ConfigStore.load(this));
            tvNote.setText(getString(R.string.import_ok));
        } else {
            tvNote.setText(getString(R.string.import_missing));
        }
    }
}
