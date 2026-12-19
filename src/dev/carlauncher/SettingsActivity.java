package dev.carlauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Car Launcher settings: background, split-view background, photo, shortcuts to the system pages we rely on. */
public class SettingsActivity extends Activity {
    static final String REPO_URL = "https://github.com/Atechsol/car-mode";
    private static final int REQ_PHOTO = 21;
    private static final int BG = 0xFF0F1318, CARD = 0xFF1A2028, INK = 0xFFF2F5F8, DIM = 0xFF93A0B0, ACCENT = 0xFF3DDC84;

    private SharedPreferences prefs;
    private float d;
    private LinearLayout root;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("carmode", MODE_PRIVATE);
        d = getResources().getDisplayMetrics().density;
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(28));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);
        build();
    }

    private int dp(float v) { return Math.round(v * d); }

    private void build() {
        root.removeAllViews();
        TextView title = text("Car Launcher", 26, INK, true);
        root.addView(title);
        root.addView(text("Settings", 14, DIM, false), lp(0, 0, 0, 14));

        int bg = prefs.getInt("bg", CarView.BG_SNOW);
        boolean hasPhoto = new File(getFilesDir(), "wallpaper.jpg").exists();
        section("Background");
        option("Snow drive", "Porsche through a snowy pine forest. Moves like you're driving.",
                thumb("car.png"), bg == CarView.BG_SNOW, new Runnable() { public void run() { setBg(CarView.BG_SNOW); } });
        option("Forest drive", "White Polo on a green forest road, with day and night looks.",
                thumb("car_polo.png"), bg == CarView.BG_FOREST, new Runnable() { public void run() { setBg(CarView.BG_FOREST); } });
        option("My photo", hasPhoto ? "Your landscape photo, with a slow drift." : "Pick a landscape photo from your phone.",
                hasPhoto ? thumbFile() : null, bg == CarView.BG_PHOTO && hasPhoto, new Runnable() { public void run() { pickPhoto(); } });
        if (hasPhoto) button("Choose a different photo", new Runnable() { public void run() { pickPhoto(); } });

        int split = prefs.getInt("splitBg", CarView.SPLIT_ART);
        section("Split view (Maps beside Car Mode)");
        option("Album colours", "The song's cover art, softly blurred, like CarPlay.",
                null, split == CarView.SPLIT_ART, new Runnable() { public void run() { setSplit(CarView.SPLIT_ART); } });
        option("Static image", "A calm, still background. Lowest battery use.",
                thumb("split_bg.jpg"), split == CarView.SPLIT_STATIC, new Runnable() { public void run() { setSplit(CarView.SPLIT_STATIC); } });

        section("Set up");
        button("Now playing access (song title and controls)", new Runnable() { public void run() { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS); } });
        button("One-tap split view (Accessibility)", new Runnable() { public void run() { open(Settings.ACTION_ACCESSIBILITY_SETTINGS); } });
        button("Phone settings", new Runnable() { public void run() { open(Settings.ACTION_SETTINGS); } });

        TextView credit = text("Car Mode is open source", 14, DIM, false);
        credit.setGravity(Gravity.CENTER);
        root.addView(credit, lp(0, 28, 0, 0));
        TextView by = text("built by @buildingaleem", 16, INK, true);
        by.setGravity(Gravity.CENTER);
        root.addView(by, lp(0, 4, 0, 0));
        TextView repo = text("github.com/Atechsol/car-mode", 13, ACCENT, false);
        repo.setGravity(Gravity.CENTER);
        repo.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(REPO_URL))); } catch (Exception ignored) { }
            }
        });
        root.addView(repo, lp(0, 6, 0, 0));
    }

    private void setBg(int v) { prefs.edit().putInt("bg", v).apply(); build(); }
    private void setSplit(int v) { prefs.edit().putInt("splitBg", v).apply(); build(); }

    private void open(String action) {
        try { startActivity(new Intent(action)); } catch (Exception e) { Toast.makeText(this, "Not available on this phone", Toast.LENGTH_SHORT).show(); }
    }

    // ---- photo ----

    private void pickPhoto() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), REQ_PHOTO);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            Uri u = data.getData();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
            int ss = 1;
            while (o.outWidth / ss > 2800) ss *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = ss;
            Bitmap b;
            try (InputStream in = getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
            if (b == null) throw new Exception("decode");
            int rot = 0;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                int ori = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
            } catch (Exception ignored) { }
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "wallpaper.jpg"))) {
                b.compress(Bitmap.CompressFormat.JPEG, 90, out);
            }
            prefs.edit().putInt("bg", CarView.BG_PHOTO).apply();
            if (b.getHeight() > b.getWidth())
                Toast.makeText(this, "That photo is portrait, so it will be cropped. Landscape looks best.", Toast.LENGTH_LONG).show();
            build();
        } catch (Exception e) {
            Toast.makeText(this, "Couldn't load that image", Toast.LENGTH_SHORT).show();
        }
    }

    // ---- small view helpers ----

    private Bitmap thumb(String asset) {
        try (InputStream in = getAssets().open(asset)) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            return BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) { return null; }
    }

    private Bitmap thumbFile() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 8;
        return BitmapFactory.decodeFile(new File(getFilesDir(), "wallpaper.jpg").getAbsolutePath(), o);
    }

    private TextView text(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private void section(String name) {
        TextView v = text(name.toUpperCase(), 12, DIM, true);
        v.setLetterSpacing(0.08f);
        root.addView(v, lp(4, 18, 0, 8));
    }

    private GradientDrawable rounded(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(16));
        if (stroke != 0) g.setStroke(dp(2), stroke);
        return g;
    }

    private void option(String title, String sub, Bitmap thumb, boolean selected, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(rounded(CARD, selected ? ACCENT : 0));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (thumb != null) iv.setImageBitmap(thumb); else iv.setBackground(rounded(0xFF2A333E, 0));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(10)); }
        });
        row.addView(iv, new LinearLayout.LayoutParams(dp(92), dp(56)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(title, 17, INK, true));
        col.addView(text(sub, 13, DIM, false));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = dp(14);
        row.addView(col, cp);
        TextView tick = text(selected ? "\u2713" : "", 22, ACCENT, true);
        row.addView(tick);
        row.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { click.run(); } });
        root.addView(row, lp(0, 0, 0, 10));
    }

    private void button(String label, final Runnable click) {
        TextView v = text(label, 15, INK, false);
        v.setPadding(dp(16), dp(14), dp(16), dp(14));
        v.setBackground(rounded(CARD, 0));
        v.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { click.run(); } });
        root.addView(v, lp(0, 0, 0, 10));
    }
}
