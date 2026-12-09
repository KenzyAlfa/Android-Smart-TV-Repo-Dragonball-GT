package io.github.maxhayim.adblocking;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Pemilih wallpaper: grid 5 gambar tema Dragon Ball GT + pilihan
 * "Default" (tanpa gambar). Bisa dinavigasi penuh dengan D-pad.
 * Pilihan tersimpan dan langsung diterapkan sebagai background aplikasi;
 * aplikasi juga mencoba menjadikannya wallpaper perangkat — bila TV
 * memblokirnya, pengguna diberi tahu dan background aplikasi tetap jalan.
 */
public class WallpaperActivity extends Activity {

    private ImageView bg;
    private GridView grid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_wallpaper);

        bg = findViewById(R.id.bg);
        WallpaperStore.applyBackground(this, bg);
        grid = findViewById(R.id.grid_wallpapers);

        grid.setAdapter(new WallpaperAdapter(this));
        grid.setOnItemClickListener((parent, view, position, id) -> select(position));
    }

    @Override
    protected void onResume() {
        super.onResume();
        WallpaperStore.applyBackground(this, bg);
    }

    private void select(int position) {
        if (position == 0) {
            WallpaperStore.setSelected(this, null);
            bg.setImageBitmap(null);
            Toast.makeText(this, R.string.toast_wallpaper_default,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String name = WallpaperStore.NAMES[position - 1];
        WallpaperStore.setSelected(this, name);
        WallpaperStore.applyBackground(this, bg);
        boolean systemOk = WallpaperStore.trySetSystemWallpaper(this, name);
        Toast.makeText(this, systemOk
                        ? R.string.toast_wallpaper_system
                        : R.string.toast_wallpaper_app_only,
                Toast.LENGTH_SHORT).show();
    }

    /** Grid: posisi 0 = Default, sisanya 5 wallpaper tema. */
    private static final class WallpaperAdapter extends BaseAdapter {

        private final Context ctx;
        private final LayoutInflater inflater;

        WallpaperAdapter(Context ctx) {
            this.ctx = ctx;
            this.inflater = LayoutInflater.from(ctx);
        }

        @Override
        public int getCount() {
            return WallpaperStore.NAMES.length + 1;
        }

        @Override
        public Object getItem(int position) {
            return position == 0 ? null : WallpaperStore.NAMES[position - 1];
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) {
                v = inflater.inflate(R.layout.item_wallpaper, parent, false);
            }
            ImageView thumb = v.findViewById(R.id.iv_thumb);
            TextView title = v.findViewById(R.id.tv_title);
            if (position == 0) {
                thumb.setImageResource(R.drawable.bg_default);
                title.setText(R.string.wallpaper_default);
            } else {
                String name = WallpaperStore.NAMES[position - 1];
                title.setText(WallpaperStore.TITLES[position - 1]);
                try {
                    Bitmap bmp = WallpaperStore.decodeSampled(ctx, name, 360, 540);
                    if (bmp != null) {
                        thumb.setImageBitmap(bmp);
                    }
                } catch (Exception e) {
                    thumb.setImageResource(R.drawable.bg_default);
                }
            }
            boolean selected = position == 0
                    ? WallpaperStore.getSelected(ctx) == null
                    : WallpaperStore.NAMES[position - 1]
                            .equals(WallpaperStore.getSelected(ctx));
            v.setBackgroundResource(selected
                    ? R.drawable.item_selected : R.drawable.item_normal);
            return v;
        }
    }
}
