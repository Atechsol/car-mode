package dev.carlauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/** Car Launcher settings, dressed like the launcher itself: sky gradient, pines, frosted glass cards. */
public class SettingsActivity extends Activity {
    static final String REPO_URL = "https://github.com/Atechsol/car-mode";
    private static final int REQ_PHOTO = 21;
    private static final int GREEN = 0xFF2FBF71, BLUE = 0xFF4A9BFF;

    private SharedPreferences prefs;
    private float d;
    private boolean dark;
    private LinearLayout root;
    private Backdrop backdrop;
    private boolean fitNext;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("carmode", MODE_PRIVATE);
        d = getResources().getDisplayMetrics().density;
        FrameLayout frame = new FrameLayout(this);
        backdrop = new Backdrop(this);
        frame.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(26), dp(22), dp(30));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        frame.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        setContentView(frame);
        getWindow().setStatusBarColor(0);
        build();
    }

    private int dp(float v) { return Math.round(v * d); }
    private int ink() { return dark ? 0xFFF2F5F8 : 0xFF16202B; }
    private int dim() { return dark ? 0xFF9AA8B8 : 0xFF5E6B7A; }

    private void build() {
        dark = prefs.getBoolean("dark", false);
        backdrop.setDark(dark);
        root.removeAllViews();

        // header: title + sun/moon toggle
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("Car Launcher", 30, ink(), true));
        titles.addView(text("Settings", 15, dim(), false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(new ThemeToggle(this), new LinearLayout.LayoutParams(dp(78), dp(40)));
        root.addView(head, lp(4, 0, 4, 6));

        int bg = prefs.getInt("bg", CarView.BG_SNOW);
        boolean hasPhoto = new File(getFilesDir(), "wallpaper.jpg").exists();
        section("Background");
        fitNext = true;
        option("Snow drive", "Porsche through a snowy pine forest. Moves like you're driving.",
                thumb("car.png"), bg == CarView.BG_SNOW, new Runnable() { public void run() { setBg(CarView.BG_SNOW); } });
        fitNext = true;
        option("Forest drive", "White E30 on a pixel-art forest road, with day and night looks.",
                thumb("car_e30.png"), bg == CarView.BG_FOREST, new Runnable() { public void run() { setBg(CarView.BG_FOREST); } });
        option("My photo", hasPhoto ? "Your landscape photo, with a slow drift." : "Pick a landscape photo from your phone.",
                hasPhoto ? thumbFile() : null, bg == CarView.BG_PHOTO && hasPhoto, new Runnable() { public void run() { pickPhoto(); } });
        if (hasPhoto) pill("Choose a different photo", new Runnable() { public void run() { pickPhoto(); } });

        int split = prefs.getInt("splitBg", CarView.SPLIT_ART);
        section("Split view (Maps beside Car Mode)");
        option("Album colours", "The song's cover art, softly blurred, like CarPlay.",
                null, split == CarView.SPLIT_ART, new Runnable() { public void run() { setSplit(CarView.SPLIT_ART); } });
        option("Static image", "A calm, still background. Lowest battery use.",
                thumb("split_bg.jpg"), split == CarView.SPLIT_STATIC, new Runnable() { public void run() { setSplit(CarView.SPLIT_STATIC); } });

        section("Places");
        field("Home", "home", "Address for the Home button in \"Where to?\"");
        field("Work", "work", "Address for the Work button");

        section("Set up");
        final boolean auto = prefs.getBoolean("autoStart", true);
        pill("Open Car Mode when plugged in and sideways: " + (auto ? "On" : "Off"),
                new Runnable() { public void run() { prefs.edit().putBoolean("autoStart", !auto).apply(); build(); } });
        final boolean leave = prefs.getBoolean("autoLeave", true);
        pill("Close Car Mode, Maps and music when unplugged and picked up: " + (leave ? "On" : "Off"),
                new Runnable() { public void run() { prefs.edit().putBoolean("autoLeave", !leave).apply(); build(); } });
        pill("Now playing access (song and turn-by-turn)", new Runnable() { public void run() { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS); } });
        pill("One-tap split view (Accessibility)", new Runnable() { public void run() { open(Settings.ACTION_ACCESSIBILITY_SETTINGS); } });
        pill("Phone settings", new Runnable() { public void run() { open(Settings.ACTION_SETTINGS); } });

        TextView credit = text("Car Mode is open source", 14, dim(), false);
        credit.setGravity(Gravity.CENTER);
        root.addView(credit, lp(0, 30, 0, 0));
        TextView by = text("built by @buildingaleem", 17, ink(), true);
        by.setGravity(Gravity.CENTER);
        root.addView(by, lp(0, 4, 0, 0));
        TextView repo = text("github.com/Atechsol/car-mode", 13, BLUE, false);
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
            if (o.outWidth <= 0 || o.outHeight <= 0) throw new Exception("not an image");
            int ss = 1;
            while (o.outWidth / ss > 2800 || o.outHeight / ss > 2800) ss *= 2;   // tall photos too, not just wide ones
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
        } catch (Exception | OutOfMemoryError e) {
            Toast.makeText(this, "Couldn't load that image", Toast.LENGTH_SHORT).show();
        }
    }

    // ---- view helpers ----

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
        TextView v = text(name.toUpperCase(), 12, dim(), true);
        v.setLetterSpacing(0.1f);
        root.addView(v, lp(6, 22, 0, 9));
    }

    /** Frosted glass: translucent vertical gradient, bright hairline, soft shadow. */
    private GradientDrawable glass(float radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? new int[]{0x40FFFFFF, 0x1FFFFFFF} : new int[]{0xE6FFFFFF, 0xB3FFFFFF});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private void lift(View v) {
        v.setElevation(dp(dark ? 4 : 7));
        v.setOutlineProvider(ViewOutlineProvider.BACKGROUND);
    }

    private void option(String title, String sub, Bitmap thumb, boolean selected, final Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(13), dp(16), dp(13));
        row.setBackground(glass(26, selected ? GREEN : (dark ? 0x55FFFFFF : 0xCCFFFFFF), selected ? 3 : 1));
        lift(row);
        ImageView iv = new ImageView(this);
        iv.setScaleType(fitNext ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
        fitNext = false;
        GradientDrawable tb = new GradientDrawable();
        tb.setCornerRadius(dp(14));
        tb.setColor(dark ? 0x22FFFFFF : 0x14000000);
        iv.setBackground(tb);
        if (thumb != null) iv.setImageBitmap(thumb);
        iv.setPadding(dp(4), dp(4), dp(4), dp(4));
        row.addView(iv, new LinearLayout.LayoutParams(dp(104), dp(62)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(title, 18, ink(), true));
        col.addView(text(sub, 13, dim(), false));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1f);
        cp.leftMargin = dp(16);
        row.addView(col, cp);
        if (selected) {
            TextView tick = text("\u2713", 16, 0xFFFFFFFF, true);
            tick.setGravity(Gravity.CENTER);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(GREEN);
            tick.setBackground(dot);
            row.addView(tick, new LinearLayout.LayoutParams(dp(28), dp(28)));
        }
        row.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { click.run(); } });
        root.addView(row, lp(0, 0, 0, 12));
    }

    private void pill(String label, final Runnable click) {
        TextView v = text(label, 15, ink(), true);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(20), dp(15), dp(20), dp(15));
        v.setBackground(glass(30, dark ? 0x55FFFFFF : 0xCCFFFFFF, 1));
        lift(v);
        v.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { click.run(); } });
        root.addView(v, lp(0, 0, 0, 12));
    }

    private void field(String label, final String key, String hint) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(6), dp(14), dp(6));
        row.setBackground(glass(30, dark ? 0x55FFFFFF : 0xCCFFFFFF, 1));
        lift(row);
        TextView l = text(label, 15, ink(), true);
        row.addView(l, new LinearLayout.LayoutParams(dp(72), -2));
        EditText e = new EditText(this);
        e.setBackground(null);
        e.setSingleLine(true);
        e.setHint(hint);
        e.setTextSize(15);
        e.setTextColor(ink());
        e.setHintTextColor(dim());
        e.setText(prefs.getString(key, ""));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { prefs.edit().putString(key, s.toString().trim()).apply(); }
        });
        row.addView(e, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(row, lp(0, 0, 0, 12));
    }

    // ---- sky gradient + pines, like the launcher ----

    private static final class Backdrop extends View {
        private boolean dark;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        Backdrop(Context c) { super(c); }
        void setDark(boolean d) { dark = d; invalidate(); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    dark ? 0xFF050B16 : 0xFFD6E0EA, dark ? 0xFF30415C : 0xFFF9FBFD, android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            tree(c, w, h, 0.18f, 0.30f, 7, dark ? 0xFF22344F : 0xFFC3D0DC, 1);
            tree(c, w, h, 0.22f, 0.20f, 5, dark ? 0xFF111E32 : 0xFFA5B6C6, 2);
        }

        private void tree(Canvas c, int w, int h, float hFrac, float wFrac, int n, int color, int seed) {
            p.setColor(color);
            for (int i = 0; i < n; i++) {
                float cx = (i + 0.5f + 0.25f * ((i * 7 + seed * 3) % 5 - 2) / 2f) * w / n;
                float th = h * hFrac * (0.8f + 0.3f * ((i * 5 + seed) % 4) / 3f), tw = h * wFrac * 0.34f;
                for (int k = 0; k < 4; k++) {
                    float top = h - th + k * th * 0.2f, bot = top + th * 0.38f, half = tw * (0.45f + 0.2f * k);
                    path.reset();
                    path.moveTo(cx, top); path.lineTo(cx + half, bot); path.lineTo(cx - half, bot); path.close();
                    c.drawPath(path, p);
                }
                c.drawRect(cx - tw * 0.06f, h - th * 0.14f, cx + tw * 0.06f, h, p);
            }
        }
    }

    // ---- sun / moon toggle (same idea as the launcher's) ----

    private final class ThemeToggle extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path moon = new Path();
        ThemeToggle(Context c) {
            super(c);
            setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    prefs.edit().putBoolean("dark", !dark).apply();
                    build();
                }
            });
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), r = h / 2f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(dark ? 0x33FFFFFF : 0x22000000);
            c.drawRoundRect(0, 0, w, h, r, r, p);
            float kx = dark ? w - r : r, k = r - 4 * d;
            p.setColor(dark ? 0xFF28324A : 0xFFFFFFFF);
            c.drawCircle(kx, r, k, p);
            float ix = dark ? r : w - r;           // the icon of the mode you'd switch to, dimmed
            p.setColor(dark ? 0x99FFFFFF : 0x66000000);
            if (dark) {                            // knob shows the moon, the sun sits on the other side
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2 * d); p.setStrokeCap(Paint.Cap.ROUND);
                c.drawCircle(ix, r, 4 * d, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(ix + (float) Math.cos(a) * 7 * d, r + (float) Math.sin(a) * 7 * d, ix + (float) Math.cos(a) * 9.5f * d, r + (float) Math.sin(a) * 9.5f * d, p);
                }
                drawMoon(c, kx, r, 8 * d, 0xFFDCE6FF);
            } else {
                drawMoon(c, ix, r, 8 * d, 0x66000000);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.2f * d); p.setStrokeCap(Paint.Cap.ROUND); p.setColor(0xFFF2A100);
                c.drawCircle(kx, r, 5 * d, p);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4;
                    c.drawLine(kx + (float) Math.cos(a) * 8 * d, r + (float) Math.sin(a) * 8 * d, kx + (float) Math.cos(a) * 11 * d, r + (float) Math.sin(a) * 11 * d, p);
                }
            }
        }

        private void drawMoon(Canvas c, float cx, float cy, float rad, int color) {
            Path a = new Path(), b = new Path();
            a.addCircle(cx, cy, rad, Path.Direction.CW);
            b.addCircle(cx + rad * 0.55f, cy - rad * 0.3f, rad * 0.85f, Path.Direction.CW);
            moon.reset();
            moon.op(a, b, Path.Op.DIFFERENCE);
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            c.drawPath(moon, p);
        }
    }
}
