package dev.carlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;

import java.util.Calendar;

/** One custom view draws the whole car dashboard: scene, glass panels, controls. */
public class CarView extends View {

    public interface Host {
        void openApp(String pkg);
        void openDialer();
        void openSettings();
        void pickWallpaper();
        void resetWallpaper();
        void mediaPrev();
        void mediaPlayPause();
        void mediaNext();
        float stepVolume(int dir);
        void onTheme(boolean dark);
        void openNotificationAccess();
        void openMapsSearch(String query);
        void startDriveLayout();
        void askDestination();
    }

    public static final String MAPS = "com.google.android.apps.maps";
    public static final String MUSIC = "com.google.android.apps.youtube.music";

    private static final int T_MAPS = 0, T_MUSIC = 1, T_PHONE = 2, T_SET = 3, T_PREV = 4, T_PLAY = 5,
            T_NEXT = 6, T_VDN = 7, T_TOGGLE = 8, T_WALL = 9, T_VUP = 10, T_SC0 = 11, T_DEST = 15, NT = 16;
    private static final float FROST = 0.085f;
    private static final int GREEN = 0xFF4FEA7B;

    private final Host host;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // geometry
    private int W, H;
    private float s = 1f, insL, insT, insR, insB;
    private final RectF statusR = new RectF(), scR = new RectF();
    private static final String[] SC_LABEL = {"Food", "Coffee", "Fuel", "Parking"};
    private static final String[] SC_QUERY = {"restaurants", "coffee", "petrol pump", "parking"};
    private static final int[] SC_COLOR = {0xFFFF8A00, 0xFFC9803F, 0xFF3FA9F5, 0xFF6C63FF};
    private final RectF clockR = new RectF(), chargeR = new RectF(), toggleR = new RectF(), wallR = new RectF(),
            mapsR = new RectF(), musicR = new RectF(), phoneR = new RectF(), setR = new RectF();
    private float carCx, carBottom, carW, horizon;
    private float playCx, playCy, playRad, skipRad, prevCx, nextCx, vdnCx, vupCx, volRad;
    private final RectF[] hit = new RectF[NT];

    // state
    private boolean dark = true;
    private boolean panel;   // narrow window (split-screen): music panel only
    private int batPct = 100;
    private boolean charging;
    private float temp;
    private int wcode;
    private boolean wday = true, wvalid;
    private String npTitle, npArtist;
    private Bitmap npArt;
    private BitmapShader artShader;
    private boolean npPlaying, npHas, npAccess = true;
    private long npPos, npDur, npStamp;
    private float vol = 0.5f, volShow;
    private Bitmap wallpaper;
    // background choice: BG_SNOW / BG_FOREST / BG_PHOTO; split view: SPLIT_ART (album colours) / SPLIT_STATIC
    static final int BG_SNOW = 0, BG_FOREST = 1, BG_PHOTO = 2, SPLIT_ART = 0, SPLIT_STATIC = 1;
    private int bgMode = BG_SNOW, splitMode = SPLIT_ART;
    private Bitmap splitStatic, artBlur;
    private NavInfo nav;
    private final RectF destR = new RectF();
    private final Paint pArrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Bitmap icMaps, icMusic, icPhone, icSettings;

    // animation
    private int perfN; private float perfMs, frostMs; private long perfT = System.nanoTime();
    private boolean running;
    private long lastNs, lastDrawNs, fastUntil;
    private int frostTick;
    private boolean frostDirty = true;
    private boolean eco;
    private float time, toggleT = 1f, sweepP = -1f;
    private final float[] press = new float[NT];
    private int down = -1;
    private boolean longFired;
    private Bitmap snap;
    private String timeStr = "12:00";
    private boolean pm;
    private long lastSecond = -1;

    // scene + frosted-glass source
    private Scene scene;
    private Bitmap frostBmp;
    private Canvas frostCanvas;
    private BitmapShader frostShader;
    private final Matrix mat = new Matrix();

    // paints
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pBmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint pClear = new Paint();
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF t1 = new RectF(), t2 = new RectF(), t3 = new RectF();
    private Shader unitTintDark, unitTintLight, unitGloss, unitBorder, discDark, discLight, unitGlossW, unitRadial;
    private final java.util.HashMap<Integer, Shader[]> tintCache = new java.util.HashMap<>();

    public CarView(Context ctx, Host host) {
        super(ctx);
        this.host = host;
        for (int i = 0; i < NT; i++) hit[i] = new RectF();
        pStroke.setStyle(Paint.Style.STROKE);
        pStroke.setStrokeCap(Paint.Cap.ROUND);
        pStroke.setStrokeJoin(Paint.Join.ROUND);
        pClear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        scene = new Scene(ctx.getAssets());
        setOnApplyWindowInsetsListener((v, ins) -> {
            DisplayCutout dc = ins.getDisplayCutout();
            if (dc != null) {
                insL = dc.getSafeInsetLeft(); insT = dc.getSafeInsetTop();
                insR = dc.getSafeInsetRight(); insB = dc.getSafeInsetBottom();
            }
            layout();
            return ins;
        });
        unitTintDark = new LinearGradient(0, 0, 0, 1, 0x3AFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP);
        unitTintLight = new LinearGradient(0, 0, 0, 1, 0xA6FFFFFF, 0x6AFFFFFF, Shader.TileMode.CLAMP);
        unitGloss = new LinearGradient(0, 0, 0, 1, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        unitGlossW = new LinearGradient(0, 0, 0, 1, 0x88FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        discDark = new LinearGradient(0, 0, 0, 1, 0xFF2A3440, 0xFF171E27, Shader.TileMode.CLAMP);
        discLight = new LinearGradient(0, 0, 0, 1, 0xFFFFFFFF, 0xFFE9EDF1, Shader.TileMode.CLAMP);
        unitRadial = new android.graphics.RadialGradient(0, 0, 1, 0xFFFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
        unitBorder = new LinearGradient(0, 0, 1, 1, new int[]{0xE6FFFFFF, 0x14FFFFFF, 0x66FFFFFF},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
    }

    // ---------------- public API ----------------

    public void setIcons(Bitmap maps, Bitmap music, Bitmap phone, Bitmap settings) {
        icMaps = maps; icMusic = music; icPhone = phone; icSettings = settings;
    }

    public void setDark(boolean d) { dark = d; toggleT = d ? 1f : 0f; frostDirty = true; }

    /** Switch theme with the sweep animation. Returns false if it could not start right now. */
    public boolean requestDark(boolean d) {
        if (d == dark) return true;
        if (W == 0) { setDark(d); return true; }
        if (sweepP >= 0) return false;
        startSweep();
        return true;
    }

    public void setBattery(int pct, boolean chg) { batPct = pct; charging = chg; eco = !chg && pct <= 20; }

    public void setWeather(float t, int code, boolean day) { temp = t; wcode = code; wday = day; wvalid = true; }

    public void setNowPlaying(boolean has, boolean access, String title, String artist, Bitmap art,
                              boolean playing, long pos, long dur) {
        npHas = has; npAccess = access; npTitle = title; npArtist = artist; npPlaying = playing;
        npPos = pos; npDur = dur; npStamp = SystemClock.elapsedRealtime();
        if (art != npArt) {
            npArt = art;
            artShader = art == null ? null : new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            // tiny two-step downscale = a cheap, smooth colour wash of the cover (CarPlay-style background)
            artBlur = art == null ? null : Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(art, 12, 12, true), 48, 48, true);
            frostDirty = true;
        }
    }

    public void setVolume01(float v) { vol = v; }

    /** Latest navigation step from Google Maps, or null when not navigating. */
    public void setNav(NavInfo n) { nav = n; }

    public void setWallpaper(Bitmap b) { wallpaper = b; frostDirty = true; }

    /** Which full-screen background, which split-view background, and the static split image. */
    public void setBackgroundMode(int bg, int split, Bitmap staticImg) {
        bgMode = bg; splitMode = split; splitStatic = staticImg;
        scene.setTheme(bg == BG_FOREST ? Scene.FOREST : Scene.SNOW);
        layout();
        frostDirty = true;
    }

    public void start() {
        if (running) return;
        running = true;
        lastNs = 0;
        lastDrawNs = 0;
        Choreographer.getInstance().postFrameCallback(frameCb);
    }

    public void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(frameCb);
    }

    private final Choreographer.FrameCallback frameCb = new Choreographer.FrameCallback() {
        @Override public void doFrame(long ns) {
            if (!running) return;
            Choreographer.getInstance().postFrameCallback(this);
            // Idle: 30 fps (15 fps on low battery). Full 60 fps only while touching or animating UI.
            boolean fast = ns < fastUntil || sweepP >= 0 || volShow > 0 || down >= 0;
            long minGap = fast ? 0 : (eco ? 60_000_000L : 28_000_000L);
            if (lastDrawNs != 0 && ns - lastDrawNs < minGap) return;
            float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (ns - lastNs) / 1e9f);
            lastNs = ns;
            lastDrawNs = ns;
            step(dt);
            invalidate();
        }
    };

    private void step(float dt) {
        time += dt;
        scene.update(dt, 1f);
        if (volShow > 0) volShow = Math.max(0f, volShow - dt);
        float k = 1f - (float) Math.exp(-dt * 12f);
        float target = dark ? 1f : 0f;
        toggleT += (target - toggleT) * k;
        for (int i = 0; i < NT; i++) press[i] += ((down == i ? 1f : 0f) - press[i]) * k;
        if (sweepP >= 0) {
            sweepP += dt / 0.95f;
            if (sweepP >= 1f) {
                sweepP = -1f;
                if (snap != null) { snap.recycle(); snap = null; }
            }
        }
        long sec = System.currentTimeMillis() / 1000;
        if (sec != lastSecond) {
            lastSecond = sec;
            Calendar cal = Calendar.getInstance();
            int h = cal.get(Calendar.HOUR);
            if (h == 0) h = 12;
            timeStr = h + ":" + (cal.get(Calendar.MINUTE) < 10 ? "0" : "") + cal.get(Calendar.MINUTE);
            pm = cal.get(Calendar.AM_PM) == Calendar.PM;
        }
    }

    // ---------------- layout ----------------

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        float dens = getResources().getDisplayMetrics().density;
        // narrow window (split-screen half) => panel layout, scaled from real density; otherwise fit the 891x411dp design
        s = (w / dens) < 640f ? Math.min(dens, Math.min(w / 400f, h / 400f)) : Math.min(w / 891f, h / 411f);
        frostBmp = Bitmap.createBitmap(Math.max(8, (int) (w * FROST)), Math.max(8, (int) (h * FROST)), Bitmap.Config.ARGB_8888);
        frostCanvas = new Canvas(frostBmp);
        frostShader = new BitmapShader(frostBmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        mat.setScale(w / (float) frostBmp.getWidth(), h / (float) frostBmp.getHeight());
        frostShader.setLocalMatrix(mat);
        layout();
    }

    private void layout() {
        if (W == 0) return;
        panel = (W / getResources().getDisplayMetrics().density) < 640f;
        for (RectF r : new RectF[]{chargeR, wallR, mapsR, phoneR, setR, destR}) r.setEmpty();
        // In split view the window can be taller than what is really visible (and sit under the status bar):
        // lay the panel out inside the visible part only.
        float hEff = H, topPad = 0;
        if (panel && isAttachedToWindow()) {
            android.graphics.Rect vr = new android.graphics.Rect();
            getWindowVisibleDisplayFrame(vr);
            int[] loc = new int[2];
            getLocationOnScreen(loc);
            hEff = Math.max(H * 0.5f, Math.min(H, vr.bottom - loc[1]));
            topPad = Math.max(0, vr.top - loc[1]);
        }
        float L = insL + (panel ? 14 : 24) * s, R = W - insR - (panel ? 14 : 24) * s, T = insT + topPad + (panel ? 12 : 16) * s;
        float cy = T + 38 * s;
        float cyC;
        float centerX = (L + R) / 2f;
        if (panel) {
            // CarPlay-style right column: status row, shortcuts card, now-playing card with controls inside
            toggleR.set(R - 96 * s, T + 4 * s, R, T + 44 * s);
            statusR.set(L, T, toggleR.left - 8 * s, T + 48 * s);
            clockR.setEmpty();
            scR.set(L, T + 56 * s, R, T + 144 * s);
            musicR.set(L, T + 152 * s, R, hEff - insB - 10 * s);
            carBottom = H * 0.8f; carW = 0; carCx = centerX;
            horizon = H * 0.62f;
            cyC = musicR.bottom - 12 * s - 27 * s;
        } else {
            toggleR.set(R - 104 * s, cy - 22 * s, R, cy + 22 * s);
            clockR.set(L, T, L + 284 * s, T + 76 * s);
            wallR.set(toggleR.left - 12 * s - 44 * s, cy - 22 * s, toggleR.left - 12 * s, cy + 22 * s);
            chargeR.set(wallR.left - 14 * s - 156 * s, cy - 26 * s, wallR.left - 14 * s, cy + 26 * s);
            float cardTop = T + 90 * s, cardH = 192 * s, cardW = 200 * s;
            mapsR.set(L, cardTop, L + cardW, cardTop + cardH);
            musicR.set(R - cardW, cardTop, R, cardTop + cardH);
            carBottom = cardTop + cardH;
            float free = musicR.left - mapsR.right - 26 * s;
            carW = Math.min(Math.min(free, 450 * s), 205 * s / scene.carAspect());
            carCx = (mapsR.right + musicR.left) / 2f;
            float carH = carW * scene.carAspect();
            horizon = carBottom - carH * 0.30f;
            cyC = carBottom + (H - insB - 14 * s - carBottom) / 2f + 2 * s;
            destR.set(mapsR.left + 22 * s, mapsR.bottom - 12 * s - 20 * s - 42 * s, mapsR.right - 22 * s, mapsR.bottom - 12 * s - 20 * s);
            phoneR.set(L, cyC - 32 * s, L + 64 * s, cyC + 32 * s);
            setR.set(R - 64 * s, cyC - 32 * s, R, cyC + 32 * s);
        }
        scene.resize(W, H, s, horizon);

        playRad = (panel ? 27 : 34) * s; skipRad = (panel ? 22 : 26) * s; volRad = (panel ? 22 : 30) * s;
        float gap = (panel ? 13 : 22) * s;
        playCx = centerX; playCy = cyC;               // [vol-] [prev] [play] [next] [vol+] centred
        prevCx = playCx - (playRad + skipRad + gap);
        nextCx = playCx + (playRad + skipRad + gap);
        vdnCx = prevCx - (skipRad + volRad + gap);
        vupCx = nextCx + (skipRad + volRad + gap);

        for (int i = 0; i < NT; i++) hit[i].setEmpty();
        hit[T_MAPS].set(mapsR); hit[T_MUSIC].set(musicR); hit[T_PHONE].set(phoneR); hit[T_SET].set(setR); hit[T_DEST].set(destR);
        hit[T_PREV].set(prevCx - skipRad, cyC - skipRad, prevCx + skipRad, cyC + skipRad);
        hit[T_PLAY].set(playCx - playRad, cyC - playRad, playCx + playRad, cyC + playRad);
        hit[T_NEXT].set(nextCx - skipRad, cyC - skipRad, nextCx + skipRad, cyC + skipRad);
        // generous touch targets for the volume buttons (easy to hit while driving)
        hit[T_VDN].set(vdnCx - volRad * 1.25f, cyC - volRad * 1.4f, vdnCx + volRad * 1.25f, cyC + volRad * 1.4f);
        hit[T_VUP].set(vupCx - volRad * 1.25f, cyC - volRad * 1.4f, vupCx + volRad * 1.25f, cyC + volRad * 1.4f);
        if (panel) {
            float iw = scR.width() / 4f;
            for (int i = 0; i < 4; i++) hit[T_SC0 + i].set(scR.left + i * iw, scR.top, scR.left + (i + 1) * iw, scR.bottom);
        }
        hit[T_TOGGLE].set(toggleR); hit[T_WALL].set(wallR);
    }

    // ---------------- theme colours ----------------

    private int ink() { return dark ? 0xFFF3F6FA : 0xFF12171C; }
    private int dim() { return dark ? 0xFFA9B4C3 : 0xFF56616D; }
    private int surface() { return dark ? 0xFF1C242E : 0xFFF6F8FA; }

    // ---------------- drawing ----------------

    @Override
    protected void onDraw(Canvas c) {
        if (W == 0) return;
        long t0 = System.nanoTime();
        drawAll(c);
        perfN++; perfMs += (System.nanoTime() - t0) / 1e6f;
        if (System.nanoTime() - perfT > 2_000_000_000L) {
            if ((getContext().getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
            android.util.Log.d("CarPerf", String.format("fps=%.1f record=%.1fms frost=%.1fms", perfN / ((System.nanoTime() - perfT) / 1e9f), perfMs / perfN, frostMs / Math.max(1, perfN)));
            perfT = System.nanoTime(); perfN = 0; perfMs = 0; frostMs = 0;
        }
        if (sweepP >= 0 && snap != null) {
            float e = sweepP < 0.5f ? 4 * sweepP * sweepP * sweepP : 1 - (float) Math.pow(-2 * sweepP + 2, 3) / 2;
            float y = H * (1f - e);                       // the line travels bottom -> top
            c.save();
            c.clipRect(0, 0, W, y);
            c.drawBitmap(snap, 0, 0, null);
            c.restore();
            float band = 70 * s;
            pFill.setShader(new LinearGradient(0, y - band, 0, y + band,
                    new int[]{0x00FFFFFF, dark ? 0x55BFD4FF : 0x66FFFFFF, 0x00FFFFFF}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(0, y - band, W, y + band, pFill);
            pFill.setShader(null);
        }
    }

    private void drawAll(Canvas c) {
        // frosted source = the background, rendered small
        long f0 = System.nanoTime();
        boolean refreshFrost = frostDirty || sweepP >= 0 || (frostTick++ % 3 == 0);
        if (refreshFrost) {
        frostDirty = false;
        frostCanvas.save();
        frostCanvas.scale(frostBmp.getWidth() / (float) W, frostBmp.getHeight() / (float) H);
        drawBackground(frostCanvas, false);
        frostCanvas.restore();
        }
        frostMs += (System.nanoTime() - f0) / 1e6f;

        drawBackground(c, true);
        if (panel) drawStatusBar(c); else drawClock(c);
        drawToggle(c);
        if (panel) drawShortcuts(c);
        if (!panel) {
            drawCharge(c);
            drawWallButton(c);
            drawMapsCard(c);
            drawTile(c, phoneR, icPhone, 0xFF2ECC71, T_PHONE);
            drawTile(c, setR, icSettings, 0xFF8E9AAF, T_SET);
        }
        drawMusicCard(c);
        drawControls(c);
    }

    private void drawBackground(Canvas c, boolean foreground) {
        if (panel) { drawSplitBackground(c); return; }
        if (bgMode == BG_PHOTO && wallpaper != null) {
            float k = Math.max(W / (float) wallpaper.getWidth(), H / (float) wallpaper.getHeight()) * 1.14f;
            float dx = (W - wallpaper.getWidth() * k) / 2f + (float) Math.sin(time * 0.12) * 0.03f * W;
            float dy = (H - wallpaper.getHeight() * k) / 2f + (float) Math.cos(time * 0.09) * 0.02f * H;
            mat.reset();
            mat.postScale(k, k);
            mat.postTranslate(dx, dy);
            c.drawBitmap(wallpaper, mat, pBmp);
            pFill.setColor(dark ? 0x55000000 : 0x26FFFFFF);
            c.drawRect(0, 0, W, H, pFill);
            return;
        }
        scene.draw(c, dark, carCx, carBottom, carW, true);
        if (foreground) scene.drawForeground(c, dark);
    }

    /** Split-view background: static, so it costs nothing and never competes with Maps for attention. */
    private void drawSplitBackground(Canvas c) {
        Bitmap b = (splitMode == SPLIT_ART && artBlur != null) ? artBlur : splitStatic;
        if (b == null) { pFill.setColor(dark ? 0xFF101418 : 0xFFE8ECF0); c.drawRect(0, 0, W, H, pFill); return; }
        float k = Math.max(W / (float) b.getWidth(), H / (float) b.getHeight());
        mat.reset();
        mat.postScale(k, k);
        mat.postTranslate((W - b.getWidth() * k) / 2f, (H - b.getHeight() * k) / 2f);
        c.drawBitmap(b, mat, pBmp);
        boolean art = b == artBlur;
        pFill.setColor(art ? (dark ? 0x80000000 : 0x8CFFFFFF) : (dark ? 0x33000000 : 0x66FFFFFF));
        c.drawRect(0, 0, W, H, pFill);
    }

    // ---- glass ----

    private RectF pressed(RectF r, int t, RectF out) {
        float k = 1f - 0.06f * press[t];
        float cx = r.centerX(), cy = r.centerY();
        out.set(cx - r.width() / 2 * k, cy - r.height() / 2 * k, cx + r.width() / 2 * k, cy + r.height() / 2 * k);
        return out;
    }

    private void unitFit(Shader sh, RectF r) {
        mat.reset();
        mat.setScale(r.width(), r.height());
        mat.postTranslate(r.left, r.top);
        sh.setLocalMatrix(mat);
    }

    /** Frosted, bevelled glass panel with layered depth shadow. */
    private void glass(Canvas c, RectF r, float rad, float depth, float tint) {
        // soft stacked shadow
        for (int i = 3; i >= 1; i--) {
            float g = i * depth * s * 3.0f;
            pFill.setColor(Color.argb((int) ((dark ? 34 : 26) * (4 - i) / 3f * Math.min(depth, 1.6f)), 0, 0, 0));
            t3.set(r.left - g * 0.5f, r.top - g * 0.2f + depth * s * 3f, r.right + g * 0.5f, r.bottom + g * 0.9f + depth * s * 3f);
            c.drawRoundRect(t3, rad + g, rad + g, pFill);
        }
        // blurred scene inside the glass
        pFill.setShader(frostShader);
        c.drawRoundRect(r, rad, rad, pFill);
        // tint
        Shader tintSh = dark ? unitTintDark : unitTintLight;
        unitFit(tintSh, r);
        pFill.setShader(tintSh);
        pFill.setAlpha((int) (255 * Math.min(1f, tint)));
        c.drawRoundRect(r, rad, rad, pFill);
        pFill.setAlpha(255);
        // specular gloss on the upper half
        t1.set(r.left, r.top, r.right, r.top + r.height() * 0.55f);
        unitFit(unitGloss, t1);
        pFill.setShader(unitGloss);
        pFill.setAlpha(dark ? 120 : 200);
        t2.set(r.left + 1.5f * s, r.top + 1.5f * s, r.right - 1.5f * s, r.top + r.height() * 0.55f);
        c.drawRoundRect(t2, rad, rad, pFill);
        pFill.setAlpha(255);
        pFill.setShader(null);
        // bevel border
        unitFit(unitBorder, r);
        pStroke.setShader(unitBorder);
        pStroke.setStrokeWidth(1.5f * s);
        t2.set(r.left + 0.75f * s, r.top + 0.75f * s, r.right - 0.75f * s, r.bottom - 0.75f * s);
        c.drawRoundRect(t2, rad, rad, pStroke);
        pStroke.setShader(null);
    }

    /** App tile: tinted glass squircle with a floating icon that casts its own shadow. */
    private void icon3d(Canvas c, RectF r, Bitmap ic, int tintColor, int t) {
        float rad = r.width() * 0.30f;
        glass(c, r, rad, 1.5f, 1f);
        // coloured body (cached unit shaders per tint)
        int key = tintColor * 31 + (dark ? 1 : 0);
        Shader[] sh = tintCache.get(key);
        if (sh == null) {
            int rr = Color.red(tintColor), gg = Color.green(tintColor), bb = Color.blue(tintColor);
            sh = new Shader[]{
                    new LinearGradient(0, 0, 0, 1, Color.argb(dark ? 170 : 205, rr, gg, bb), Color.argb(dark ? 60 : 85, rr, gg, bb), Shader.TileMode.CLAMP),
                    new android.graphics.RadialGradient(0, 0, 1, Color.argb(110, rr, gg, bb), 0x00000000, Shader.TileMode.CLAMP)};
            tintCache.put(key, sh);
        }
        unitFit(sh[0], r);
        pFill.setShader(sh[0]);
        c.drawRoundRect(r, rad, rad, pFill);
        // gloss over the colour
        t2.set(r.left + 2 * s, r.top + 2 * s, r.right - 2 * s, r.top + r.height() * 0.50f);
        unitFit(unitGlossW, t2);
        pFill.setShader(unitGlossW);
        c.drawRoundRect(t2, rad, rad, pFill);
        // bottom glow
        mat.reset();
        mat.setScale(r.width() * 0.7f, r.width() * 0.7f);
        mat.postTranslate(r.centerX(), r.bottom);
        sh[1].setLocalMatrix(mat);
        pFill.setShader(sh[1]);
        c.save();
        c.clipRect(r);
        c.drawRoundRect(r, rad, rad, pFill);
        c.restore();
        pFill.setShader(null);
        if (ic == null) return;
        float sz = r.width() * 0.93f;        // adaptive foreground has 18% safe margin
        float lift = r.width() * 0.04f * (1f - press[t]);
        // drop shadow of the floating glyph
        pBmp.setColorFilter(new android.graphics.PorterDuffColorFilter(0x66000000, PorterDuff.Mode.SRC_IN));
        for (int i = 0; i < 3; i++) {
            float o = r.width() * (0.045f + 0.03f * i);
            t1.set(r.centerX() - sz / 2, r.centerY() - sz / 2 + o, r.centerX() + sz / 2, r.centerY() + sz / 2 + o);
            pBmp.setAlpha(60 - i * 15);
            c.drawBitmap(ic, null, t1, pBmp);
        }
        pBmp.setColorFilter(null);
        pBmp.setAlpha(255);
        t1.set(r.centerX() - sz / 2, r.centerY() - sz / 2 - lift, r.centerX() + sz / 2, r.centerY() + sz / 2 - lift);
        c.drawBitmap(ic, null, t1, pBmp);
    }

    private void drawTile(Canvas c, RectF base, Bitmap ic, int tint, int t) {
        RectF r = pressed(base, t, new RectF());
        icon3d(c, r, ic, tint, t);
    }

    // ---- text helpers ----

    private void text(Canvas c, String str, float x, float y, float size, int color, Typeface tf, Paint.Align al) {
        tp.setTextSize(size);
        tp.setColor(color);
        tp.setTypeface(tf);
        tp.setTextAlign(al);
        c.drawText(str, x, y, tp);
    }

    private String fit(String str, float size, Typeface tf, float maxW) {
        tp.setTextSize(size);
        tp.setTypeface(tf);
        return TextUtils.ellipsize(str, tp, maxW, TextUtils.TruncateAt.END).toString();
    }

    private static final Typeface BOLD = Typeface.create("sans-serif-medium", Typeface.BOLD);
    private static final Typeface MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface REG = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MONO = Typeface.create("monospace", Typeface.BOLD);

    // ---- clock + weather ----

    private void drawClock(Canvas c) {
        RectF r = clockR;
        glass(c, r, r.height() / 2f, 1.2f, 1f);
        // weather capsule
        RectF sp = new RectF(r.left + 7 * s, r.top + 7 * s, r.left + 57 * s, r.bottom - 7 * s);
        pFill.setColor(dark ? 0x59000000 : 0x1F000000);
        c.drawRoundRect(sp, 22 * s, 22 * s, pFill);
        pStroke.setColor(0x26FFFFFF);
        pStroke.setStrokeWidth(1f * s);
        c.drawRoundRect(sp, 22 * s, 22 * s, pStroke);
        drawWeatherIcon(c, sp.centerX(), sp.top + 21 * s, 11 * s);
        text(c, wvalid ? Math.round(temp) + "\u00B0" : "--\u00B0", sp.centerX(), sp.bottom - 9 * s, 12.5f * s, ink(), BOLD, Paint.Align.CENTER);

        // striped digital time
        float tl = sp.right + 10 * s, tr = r.right - 50 * s;
        t1.set(tl, r.top + 6 * s, tr, r.bottom - 6 * s);
        int layer = c.saveLayer(t1, null);
        tp.setTypeface(MONO);
        tp.setTextSize(46 * s);
        float tw = tp.measureText(timeStr);
        float size = tw > t1.width() ? 46 * s * t1.width() / tw : 46 * s;
        text(c, timeStr, t1.centerX(), t1.centerY() + size * 0.34f, size, ink(), MONO, Paint.Align.CENTER);
        for (float y = t1.top; y < t1.bottom; y += 4.4f * s) c.drawRect(t1.left, y, t1.right, y + 1.5f * s, pClear);
        c.restoreToCount(layer);
        // AM / PM
        int faint = (dim() & 0x00FFFFFF) | 0x77000000;
        text(c, "AM", r.right - 27 * s, r.centerY() - 5 * s, 13 * s, pm ? faint : ink(), BOLD, Paint.Align.CENTER);
        text(c, "PM", r.right - 27 * s, r.centerY() + 15 * s, 13 * s, pm ? ink() : faint, BOLD, Paint.Align.CENTER);
    }

    private void drawWeatherIcon(Canvas c, float cx, float cy, float r) {
        int code = wcode;
        boolean clear = !wvalid || code == 0 || code == 1;
        if (clear && wday) {
            pStroke.setColor(0x55FFD54A); pStroke.setStrokeWidth(1.2f * s);
            c.drawCircle(cx, cy, r * 1.05f, pStroke);
            pStroke.setColor(0x88FFD54A);
            c.drawCircle(cx, cy, r * 0.78f, pStroke);
            pFill.setColor(0xFFFFD54A);
            c.drawCircle(cx, cy, r * 0.5f, pFill);
        } else if (clear) {
            pFill.setColor(0xFFDDE6FF);
            c.drawCircle(cx, cy, r * 0.62f, pFill);
            pFill.setColor(dark ? 0xFF2B3748 : 0xFFDDE6EE);
            c.drawCircle(cx + r * 0.32f, cy - r * 0.2f, r * 0.55f, pFill);
        } else {
            pFill.setColor(dark ? 0xFFD6DEE8 : 0xFF8A98A8);
            c.drawCircle(cx - r * 0.35f, cy + r * 0.1f, r * 0.45f, pFill);
            c.drawCircle(cx + r * 0.15f, cy - r * 0.15f, r * 0.55f, pFill);
            c.drawCircle(cx + r * 0.55f, cy + r * 0.15f, r * 0.4f, pFill);
            c.drawRect(cx - r * 0.35f, cy + r * 0.1f, cx + r * 0.55f, cy + r * 0.55f, pFill);
            boolean rain = (code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95;
            boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
            pStroke.setStrokeWidth(1.6f * s);
            if (rain) {
                pStroke.setColor(0xFF5AB0FF);
                for (int i = -1; i <= 1; i++) c.drawLine(cx + i * r * 0.45f, cy + r * 0.7f, cx + i * r * 0.45f - r * 0.12f, cy + r * 1.05f, pStroke);
            } else if (snow) {
                pFill.setColor(0xFFFFFFFF);
                for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * r * 0.45f, cy + r * 0.88f, r * 0.11f, pFill);
            }
        }
    }

    // ---- charge capsule ----

    private void bolt(Canvas c, float cx, float cy, float h, int color) {
        float w = h * 0.78f, x0 = cx - w / 2, y0 = cy - h / 2;
        path.reset();
        path.moveTo(x0 + 0.60f * w, y0);
        path.lineTo(x0 + 0.10f * w, y0 + 0.58f * h);
        path.lineTo(x0 + 0.46f * w, y0 + 0.58f * h);
        path.lineTo(x0 + 0.34f * w, y0 + h);
        path.lineTo(x0 + 0.92f * w, y0 + 0.40f * h);
        path.lineTo(x0 + 0.55f * w, y0 + 0.40f * h);
        path.close();
        pFill.setColor(color);
        c.drawPath(path, pFill);
        pStroke.setColor(color);
        pStroke.setStrokeWidth(h * 0.09f);
        c.drawPath(path, pStroke);
    }

    private void drawCharge(Canvas c) {
        RectF r = chargeR;
        glass(c, r, r.height() / 2f, 1.1f, 1f);
        float cx = r.right - 30 * s, cy = r.centerY(), rad = 17 * s;
        int col = charging ? GREEN : (batPct <= 15 ? 0xFFFF5252 : ink());
        pStroke.setStrokeWidth(4.6f * s);
        pStroke.setColor(dark ? 0x55FFFFFF : 0x44000000);
        t1.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(t1, 0, 360, false, pStroke);
        pStroke.setColor(col);
        c.drawArc(t1, -90, 360f * Math.max(0.02f, batPct / 100f), false, pStroke);
        if (charging) bolt(c, cx, cy, rad * 1.15f, GREEN);
        text(c, batPct + "%", cx - rad - 14 * s, cy + 2 * s, 23 * s, ink(), BOLD, Paint.Align.RIGHT);
        text(c, charging ? "Charging" : "Battery", cx - rad - 14 * s, cy + 17 * s, 11 * s, charging ? GREEN : dim(), MED, Paint.Align.RIGHT);
    }

    // ---- toggle + wallpaper buttons ----

    private void drawWallButton(Canvas c) {
        RectF rr = pressed(wallR, T_WALL, new RectF());
        glass(c, rr, rr.width() / 2f, 1.1f, 1f);
        // picture glyph
        float cx = rr.centerX(), cy = rr.centerY(), u = rr.width();
        pStroke.setColor(ink());
        pStroke.setStrokeWidth(1.9f * s);
        t1.set(cx - u * 0.25f, cy - u * 0.20f, cx + u * 0.25f, cy + u * 0.20f);
        c.drawRoundRect(t1, 3 * s, 3 * s, pStroke);
        pFill.setColor(ink());
        c.drawCircle(cx + u * 0.10f, cy - u * 0.07f, u * 0.045f, pFill);
        path.reset();
        path.moveTo(cx - u * 0.22f, cy + u * 0.16f);
        path.lineTo(cx - u * 0.06f, cy - u * 0.02f);
        path.lineTo(cx + u * 0.04f, cy + u * 0.08f);
        path.lineTo(cx + u * 0.12f, cy + u * 0.02f);
        path.lineTo(cx + u * 0.22f, cy + u * 0.16f);
        c.drawPath(path, pStroke);
    }

    private void drawToggle(Canvas c) {
        RectF r = pressed(toggleR, T_TOGGLE, new RectF());
        pFill.setColor(0x00000000);
        glass(c, r, r.height() / 2f, 1.1f, 1f);
        float kr = r.height() / 2f - 3.5f * s;
        float kx = r.left + 3.5f * s + kr + (r.width() - 7 * s - 2 * kr) * toggleT;
        pFill.setColor(dark ? 0xFF3B4655 : 0xFFE2E4E8);
        // knob with soft shadow
        pFill.setShadowLayer(4 * s, 0, 1.5f * s, 0x40000000);
        c.drawCircle(kx, r.centerY(), kr, pFill);
        pFill.clearShadowLayer();
        float sunX = r.left + 3.5f * s + kr, moonX = r.right - 3.5f * s - kr;
        // sun
        int sunCol = toggleT < 0.5f ? 0xFF111111 : 0x889AA4B2;
        pFill.setColor(sunCol);
        c.drawCircle(sunX, r.centerY(), 5 * s, pFill);
        pStroke.setColor(sunCol);
        pStroke.setStrokeWidth(1.6f * s);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            c.drawLine(sunX + (float) Math.cos(a) * 8 * s, r.centerY() + (float) Math.sin(a) * 8 * s,
                    sunX + (float) Math.cos(a) * 11 * s, r.centerY() + (float) Math.sin(a) * 11 * s, pStroke);
        }
        // moon
        int moonCol = toggleT > 0.5f ? 0xFFF2F5FA : 0x88A3ABB6;
        Path moon = new Path(), cut = new Path();
        moon.addCircle(moonX, r.centerY(), 8 * s, Path.Direction.CW);
        cut.addCircle(moonX + 4.5f * s, r.centerY() - 3 * s, 7 * s, Path.Direction.CW);
        moon.op(cut, Path.Op.DIFFERENCE);
        pFill.setColor(moonCol);
        c.drawPath(moon, pFill);
    }

    // ---- Maps card ----

    private void drawMapsCard(Canvas c) {
        RectF r = pressed(mapsR, T_MAPS, new RectF());
        glass(c, r, 28 * s, 1.7f, 1f);
        t2.set(r.left + 14 * s, r.top + 14 * s, r.left + 78 * s, r.top + 78 * s);
        icon3d(c, new RectF(t2), icMaps, 0xFF4285F4, T_MAPS);
        text(c, "Maps", r.left + 90 * s, r.top + 44 * s, 23 * s, ink(), BOLD, Paint.Align.LEFT);
        boolean navOn = navShown();
        text(c, fit(navOn && nav.trip != null && !nav.trip.isEmpty() ? nav.trip : (navOn ? "Navigating" : "Split view"), 12.5f * s, MED, r.right - r.left - 100 * s),
                r.left + 90 * s, r.top + 63 * s, 12.5f * s, navOn ? 0xFF4A9BFF : dim(), MED, Paint.Align.LEFT);
        RectF m = new RectF(r.left + 12 * s, r.top + 92 * s, r.right - 12 * s, r.bottom - 12 * s);
        if (navOn) { drawNav(c, m); return; }
        // decorative live-style map
        pFill.setColor(dark ? 0x66101A28 : 0x55FFFFFF);
        c.drawRoundRect(m, 16 * s, 16 * s, pFill);
        float w = m.width(), h = m.height();
        pFill.setColor(dark ? 0x3328A867 : 0x3322A05A);
        c.drawRoundRect(m.left + w * 0.64f, m.top + h * 0.12f, m.left + w * 0.9f, m.top + h * 0.42f, 6 * s, 6 * s, pFill);
        pFill.setColor(dark ? 0x334A8DFF : 0x334A8DFF);
        c.drawRoundRect(m.left + w * 0.08f, m.top + h * 0.10f, m.left + w * 0.26f, m.top + h * 0.40f, 6 * s, 6 * s, pFill);
        pStroke.setColor(dark ? 0x40FFFFFF : 0x50FFFFFF);
        pStroke.setStrokeWidth(2.2f * s);
        float[] vx = {0.18f, 0.34f, 0.50f, 0.74f}, hy = {0.25f, 0.55f, 0.82f};
        for (float f : vx) c.drawLine(m.left + w * f, m.top + 8 * s, m.left + w * f, m.bottom - 8 * s, pStroke);
        for (float f : hy) c.drawLine(m.left + 8 * s, m.top + h * f, m.right - 8 * s, m.top + h * f, pStroke);
        // route
        float[] rx = {0.10f, 0.34f, 0.34f, 0.74f, 0.74f, 0.90f}, ry = {0.82f, 0.82f, 0.55f, 0.55f, 0.25f, 0.25f};
        path.reset();
        for (int i = 0; i < rx.length; i++) {
            float px = m.left + w * rx[i], py = m.top + h * ry[i];
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        pStroke.setColor(0xFF4A9BFF);
        pStroke.setStrokeWidth(4f * s);
        c.drawPath(path, pStroke);
        // moving dot along the route
        android.graphics.PathMeasure pmz = new android.graphics.PathMeasure(path, false);
        float[] pos = new float[2];
        pmz.getPosTan(pmz.getLength() * ((time % 7f) / 7f), pos, null);
        pFill.setColor(0x554A9BFF);
        c.drawCircle(pos[0], pos[1], 9 * s, pFill);
        pFill.setColor(0xFFFFFFFF);
        c.drawCircle(pos[0], pos[1], 5 * s, pFill);
        pFill.setColor(0xFF4A9BFF);
        c.drawCircle(pos[0], pos[1], 3.2f * s, pFill);
        // "Where to?" pill on top of the map
        RectF pill = destR;
        pFill.setColor(dark ? 0xE61E2A3A : 0xF2FFFFFF);
        c.drawRoundRect(pill, pill.height() / 2f, pill.height() / 2f, pFill);
        float ik = 0.94f + 0.06f * (1f - press[T_DEST]);
        pStroke.setColor(0xFF4A9BFF);
        pStroke.setStrokeWidth(2.6f * s);
        float mx = pill.left + 24 * s, my = pill.centerY() - 1.5f * s;
        c.drawCircle(mx, my, 6 * s * ik, pStroke);
        c.drawLine(mx + 4.4f * s, my + 4.4f * s, mx + 9 * s, my + 9 * s, pStroke);
        text(c, "Where to?", pill.left + 42 * s, pill.centerY() + 5.5f * s, 16 * s, dark ? 0xFFEAF0F7 : 0xFF1B2634, BOLD, Paint.Align.LEFT);
    }

    private boolean navShown() { return nav != null && !panel; }

    /** Next manoeuvre arrow, distance and instruction, inside the Maps card. */
    private void drawNav(Canvas c, RectF m) {
        pFill.setColor(dark ? 0x66101A28 : 0x55FFFFFF);
        c.drawRoundRect(m, 16 * s, 16 * s, pFill);
        drawTurn(c, nav.turn, m.left + 40 * s, m.centerY() - 8 * s, 25 * s, dark ? 0xFFFFFFFF : 0xFF14202E);
        float x = m.left + 80 * s;
        String d = nav.dist == null || nav.dist.isEmpty() ? "" : nav.dist;
        text(c, fit(d, 27 * s, BOLD, m.right - x - 6 * s), x, m.top + m.height() * 0.40f, 27 * s, ink(), BOLD, Paint.Align.LEFT);
        String ins = nav.instr == null ? "" : nav.instr;
        text(c, fit(ins, 12.5f * s, MED, m.width() - 20 * s), m.left + 12 * s, m.bottom - 12 * s, 12.5f * s, dim(), MED, Paint.Align.LEFT);
    }

    /** Vector turn arrows (u = half size). */
    private void drawTurn(Canvas c, int turn, float cx, float cy, float u, int color) {
        pArrow.setColor(color);
        pArrow.setStyle(Paint.Style.STROKE);
        pArrow.setStrokeCap(Paint.Cap.ROUND);
        pArrow.setStrokeJoin(Paint.Join.ROUND);
        pArrow.setStrokeWidth(u * 0.26f);
        float[] p;   // polyline in unit coordinates (x right, y down), last segment carries the arrow head
        switch (turn) {
            case NavInfo.LEFT:     p = new float[]{0.3f, 0.9f, 0.3f, 0.1f, -0.45f, 0.1f}; break;
            case NavInfo.RIGHT:    p = new float[]{-0.3f, 0.9f, -0.3f, 0.1f, 0.45f, 0.1f}; break;
            case NavInfo.SLIGHT_L: p = new float[]{0.3f, 0.9f, 0.3f, 0.25f, -0.2f, -0.45f}; break;
            case NavInfo.SLIGHT_R: p = new float[]{-0.3f, 0.9f, -0.3f, 0.25f, 0.2f, -0.45f}; break;
            case NavInfo.SHARP_L:  p = new float[]{0.4f, 0.9f, 0.4f, -0.1f, -0.35f, 0.5f}; break;
            case NavInfo.SHARP_R:  p = new float[]{-0.4f, 0.9f, -0.4f, -0.1f, 0.35f, 0.5f}; break;
            case NavInfo.UTURN:    p = new float[]{0.45f, 0.9f, 0.45f, -0.25f, 0.2f, -0.7f, -0.3f, -0.7f, -0.55f, -0.25f, -0.55f, 0.35f}; break;
            case NavInfo.ROUNDABOUT:
                pArrow.setStyle(Paint.Style.STROKE);
                c.drawCircle(cx, cy + u * 0.2f, u * 0.42f, pArrow);
                c.drawLine(cx, cy + u * 0.95f, cx, cy + u * 0.62f, pArrow);
                p = new float[]{0f, -0.22f, 0f, -0.85f};
                break;
            case NavInfo.ARRIVE:
                pFill.setColor(color);
                c.drawCircle(cx, cy - u * 0.25f, u * 0.55f, pFill);
                path.reset();
                path.moveTo(cx - u * 0.45f, cy - u * 0.05f); path.lineTo(cx + u * 0.45f, cy - u * 0.05f); path.lineTo(cx, cy + u * 0.9f); path.close();
                c.drawPath(path, pFill);
                pFill.setColor(dark ? 0xFF28324A : 0xFFFFFFFF);
                c.drawCircle(cx, cy - u * 0.25f, u * 0.2f, pFill);
                return;
            default:               p = new float[]{0f, 0.9f, 0f, -0.45f}; break;
        }
        int n = p.length / 2;
        path.reset();
        path.moveTo(cx + p[0] * u, cy + p[1] * u);
        for (int i = 1; i < n - 1; i++) path.lineTo(cx + p[2 * i] * u, cy + p[2 * i + 1] * u);
        // stop the shaft short of the tip; the head triangle closes the gap
        float tx = p[2 * n - 2], ty = p[2 * n - 1], fx = p[2 * n - 4], fy = p[2 * n - 3];
        float dx = tx - fx, dy = ty - fy, len = (float) Math.hypot(dx, dy);
        dx /= len; dy /= len;
        float head = 0.5f;
        path.lineTo(cx + (tx - dx * head * 0.6f) * u, cy + (ty - dy * head * 0.6f) * u);
        c.drawPath(path, pArrow);
        pFill.setColor(color);
        path.reset();
        path.moveTo(cx + (tx + dx * head * 0.55f) * u, cy + (ty + dy * head * 0.55f) * u);
        path.lineTo(cx + (tx - dx * head * 0.45f - dy * head * 0.62f) * u, cy + (ty - dy * head * 0.45f + dx * head * 0.62f) * u);
        path.lineTo(cx + (tx - dx * head * 0.45f + dy * head * 0.62f) * u, cy + (ty - dy * head * 0.45f - dx * head * 0.62f) * u);
        path.close();
        c.drawPath(path, pFill);
    }

    // ---- Music card ----

    private void drawMusicCard(Canvas c) {
        RectF r = pressed(musicR, T_MUSIC, new RectF());
        glass(c, r, 28 * s, 1.7f, 1f);
        if (panel) { drawMusicPanel(c, r); return; }
        RectF art = new RectF(r.left + 14 * s, r.top + 14 * s, r.left + 110 * s, r.top + 110 * s);
        if (npHas && artShader != null && npArt != null) {
            // shadow
            pFill.setColor(0x44000000);
            c.drawRoundRect(art.left + 2 * s, art.top + 7 * s, art.right - 2 * s, art.bottom + 5 * s, 22 * s, 22 * s, pFill);
            mat.reset();
            mat.postScale(art.width() / npArt.getWidth(), art.height() / npArt.getHeight());
            mat.postTranslate(art.left, art.top);
            artShader.setLocalMatrix(mat);
            pFill.setShader(artShader);
            c.drawRoundRect(art, 22 * s, 22 * s, pFill);
            pFill.setShader(null);
            pStroke.setColor(0x55FFFFFF);
            pStroke.setStrokeWidth(1.4f * s);
            c.drawRoundRect(art, 22 * s, 22 * s, pStroke);
        } else {
            icon3d(c, new RectF(art), icMusic, 0xFFFF2D55, T_MUSIC);
        }
        // equalizer bars
        float bx = art.right + 14 * s, base = art.bottom - 6 * s;
        for (int i = 0; i < 4; i++) {
            float hgt = npPlaying ? (0.35f + 0.65f * (0.5f + 0.5f * (float) Math.sin(time * (5 + i * 1.7) + i * 1.3))) * 52 * s : 0.18f * 52 * s;
            pFill.setColor(npPlaying ? (dark ? 0xFFFF5C7C : 0xFFE5254B) : dim());
            c.drawRoundRect(bx + i * 12 * s, base - hgt, bx + i * 12 * s + 7 * s, base, 3.5f * s, 3.5f * s, pFill);
        }
        String title = npHas && npTitle != null ? npTitle : "YT Music";
        String artist = npHas ? (npArtist != null ? npArtist : "") : (npAccess ? "Tap to open" : "Tap to enable now playing");
        float maxW = r.width() - 28 * s;
        text(c, fit(title, 17 * s, BOLD, maxW), r.left + 14 * s, r.top + 136 * s, 17 * s, ink(), BOLD, Paint.Align.LEFT);
        text(c, fit(artist, 12.5f * s, MED, maxW), r.left + 14 * s, r.top + 155 * s, 12.5f * s, dim(), MED, Paint.Align.LEFT);
        // progress
        float pr = progress();
        RectF bar = new RectF(r.left + 14 * s, r.bottom - 20 * s, r.right - 14 * s, r.bottom - 15 * s);
        pFill.setColor(dark ? 0x40FFFFFF : 0x33000000);
        c.drawRoundRect(bar, 3 * s, 3 * s, pFill);
        if (pr > 0) {
            pFill.setColor(ink());
            c.drawRoundRect(bar.left, bar.top, bar.left + bar.width() * pr, bar.bottom, 3 * s, 3 * s, pFill);
        }
    }

    private void drawStatusBar(Canvas c) {
        RectF r = statusR;
        glass(c, r, r.height() / 2f, 1.1f, 1f);
        drawWeatherIcon(c, r.left + 26 * s, r.centerY(), 11 * s);
        text(c, wvalid ? Math.round(temp) + "\u00B0" : "--\u00B0", r.left + 44 * s, r.centerY() + 5.5f * s, 16 * s, ink(), BOLD, Paint.Align.LEFT);
        text(c, timeStr + " " + (pm ? "PM" : "AM"), r.centerX() + 4 * s, r.centerY() + 7.5f * s, 22 * s, ink(), BOLD, Paint.Align.CENTER);
        int col = charging ? GREEN : (batPct <= 15 ? 0xFFFF5252 : ink());
        text(c, batPct + "%", r.right - 16 * s, r.centerY() + 5.5f * s, 15 * s, col, BOLD, Paint.Align.RIGHT);
        if (charging) bolt(c, r.right - 62 * s, r.centerY(), 17 * s, GREEN);
    }

    private void drawShortcuts(Canvas c) {
        glass(c, scR, 26 * s, 1.5f, 1f);
        float iw = scR.width() / 4f;
        for (int i = 0; i < 4; i++) {
            float cx = scR.left + iw * (i + 0.5f), cy = scR.top + 33 * s, k = 1f - 0.08f * press[T_SC0 + i];
            float rad = 22 * s * k;
            pFill.setColor(SC_COLOR[i]);
            c.drawCircle(cx, cy, rad, pFill);
            pFill.setColor(0x44FFFFFF);
            t1.set(cx - rad * 0.8f, cy - rad * 0.92f, cx + rad * 0.8f, cy - rad * 0.05f);
            c.drawOval(t1, pFill);
            shortcutGlyph(c, i, cx, cy, rad * 0.5f);
            text(c, SC_LABEL[i], cx, scR.bottom - 12 * s, 13 * s, ink(), MED, Paint.Align.CENTER);
        }
    }

    private void shortcutGlyph(Canvas c, int i, float cx, float cy, float u) {
        pStroke.setColor(0xFFFFFFFF);
        pFill.setColor(0xFFFFFFFF);
        pStroke.setStrokeWidth(u * 0.2f);
        switch (i) {
            case 0:  // fork + knife
                c.drawLine(cx - u * 0.55f, cy - u * 0.95f, cx - u * 0.55f, cy + u * 0.95f, pStroke);
                c.drawLine(cx - u * 0.95f, cy - u * 0.95f, cx - u * 0.95f, cy - u * 0.15f, pStroke);
                c.drawLine(cx - u * 0.15f, cy - u * 0.95f, cx - u * 0.15f, cy - u * 0.15f, pStroke);
                c.drawLine(cx - u * 0.95f, cy - u * 0.15f, cx - u * 0.15f, cy - u * 0.15f, pStroke);
                c.drawLine(cx + u * 0.6f, cy - u * 0.95f, cx + u * 0.6f, cy + u * 0.95f, pStroke);
                c.drawRoundRect(cx + u * 0.4f, cy - u * 0.95f, cx + u * 0.95f, cy + u * 0.1f, u * 0.2f, u * 0.2f, pFill);
                break;
            case 1:  // cup
                c.drawRoundRect(cx - u * 0.85f, cy - u * 0.35f, cx + u * 0.55f, cy + u * 0.75f, u * 0.25f, u * 0.25f, pFill);
                t1.set(cx + u * 0.3f, cy - u * 0.15f, cx + u * 1.0f, cy + u * 0.45f);
                c.drawArc(t1, -90, 180, false, pStroke);
                c.drawLine(cx - u * 0.95f, cy + u * 0.95f, cx + u * 0.65f, cy + u * 0.95f, pStroke);
                break;
            case 2:  // pump
                c.drawRoundRect(cx - u * 0.8f, cy - u * 0.95f, cx + u * 0.3f, cy + u * 0.95f, u * 0.2f, u * 0.2f, pFill);
                pFill.setColor(SC_COLOR[2]);
                c.drawRect(cx - u * 0.55f, cy - u * 0.7f, cx + u * 0.05f, cy - u * 0.15f, pFill);
                pFill.setColor(0xFFFFFFFF);
                c.drawLine(cx + u * 0.3f, cy - u * 0.3f, cx + u * 0.85f, cy - u * 0.3f, pStroke);
                c.drawLine(cx + u * 0.85f, cy - u * 0.3f, cx + u * 0.85f, cy + u * 0.5f, pStroke);
                break;
            default: // P
                text(c, "P", cx, cy + u * 0.78f, u * 2.3f, 0xFFFFFFFF, BOLD, Paint.Align.CENTER);
        }
    }

    /** CarPlay-style now-playing card: art + title on top, progress, controls inside the card. */
    private void drawMusicPanel(Canvas c, RectF r) {
        RectF art = new RectF(r.left + 16 * s, r.top + 16 * s, r.left + 112 * s, r.top + 112 * s);
        if (npHas && artShader != null && npArt != null) {
            pFill.setColor(0x44000000);
            c.drawRoundRect(art.left + 2 * s, art.top + 8 * s, art.right - 2 * s, art.bottom + 6 * s, 22 * s, 22 * s, pFill);
            mat.reset();
            mat.postScale(art.width() / npArt.getWidth(), art.height() / npArt.getHeight());
            mat.postTranslate(art.left, art.top);
            artShader.setLocalMatrix(mat);
            pFill.setShader(artShader);
            c.drawRoundRect(art, 22 * s, 22 * s, pFill);
            pFill.setShader(null);
        } else {
            icon3d(c, new RectF(art), icMusic, 0xFFFF2D55, T_MUSIC);
        }
        float tx = art.right + 16 * s, maxW = r.right - tx - 16 * s;
        String title = npHas && npTitle != null ? npTitle : "YT Music";
        String artist = npHas ? (npArtist != null ? npArtist : "") : (npAccess ? "Tap to open" : "Tap to enable now playing");
        text(c, fit(title, 20 * s, BOLD, maxW), tx, r.top + 48 * s, 20 * s, ink(), BOLD, Paint.Align.LEFT);
        text(c, fit(artist, 14 * s, MED, maxW), tx, r.top + 72 * s, 14 * s, dim(), MED, Paint.Align.LEFT);
        for (int i = 0; i < 5; i++) {
            float hgt = npPlaying ? (0.3f + 0.7f * (0.5f + 0.5f * (float) Math.sin(time * (5 + i * 1.6) + i * 1.3))) * 26 * s : 0.16f * 26 * s;
            pFill.setColor(npPlaying ? (dark ? 0xFFFF5C7C : 0xFFE5254B) : dim());
            c.drawRoundRect(tx + i * 12 * s, r.top + 106 * s - hgt, tx + i * 12 * s + 7 * s, r.top + 106 * s, 3.5f * s, 3.5f * s, pFill);
        }
        float pr = progress();
        float by = r.top + 140 * s;
        RectF bar = new RectF(r.left + 18 * s, by, r.right - 18 * s, by + 5 * s);
        pFill.setColor(dark ? 0x40FFFFFF : 0x33000000);
        c.drawRoundRect(bar, 3 * s, 3 * s, pFill);
        if (pr > 0) {
            pFill.setColor(ink());
            c.drawRoundRect(bar.left, bar.top, bar.left + bar.width() * pr, bar.bottom, 3 * s, 3 * s, pFill);
        }
        if (npHas && npDur > 0) {
            long p = (long) (pr * npDur) / 1000, d = npDur / 1000;
            text(c, (p / 60) + ":" + (p % 60 < 10 ? "0" : "") + (p % 60), bar.left, bar.top - 7 * s, 11 * s, dim(), MED, Paint.Align.LEFT);
            text(c, (d / 60) + ":" + (d % 60 < 10 ? "0" : "") + (d % 60), bar.right, bar.top - 7 * s, 11 * s, dim(), MED, Paint.Align.RIGHT);
        }
    }

    private float progress() {
        if (!npHas || npDur <= 0) return 0f;
        long p = npPos + (npPlaying ? SystemClock.elapsedRealtime() - npStamp : 0);
        return Math.max(0f, Math.min(1f, p / (float) npDur));
    }

    // ---- bottom controls: volume dial + transport ----

    private void drawControls(Canvas c) {
        float cy = playCy;
        drawVolBtn(c, vdnCx, cy, volRad, false);
        drawVolBtn(c, vupCx, cy, volRad, true);
        drawRoundBtn(c, prevCx, cy, skipRad, T_PREV, 0, 0f);
        drawRoundBtn(c, playCx, cy, playRad, T_PLAY, npPlaying ? 3 : 1, progress());
        drawRoundBtn(c, nextCx, cy, skipRad, T_NEXT, 2, 0f);
        if (volShow > 0) drawVolLabel(c);
    }

    private void disc(Canvas c, float cx, float cy, float rad, float lift) {
        for (int i = 3; i >= 1; i--) {
            pFill.setColor(Color.argb((int) ((dark ? 36 : 26) * (4 - i) / 3f), 0, 0, 0));
            c.drawCircle(cx, cy + lift * (0.4f + i * 0.5f), rad + i * lift * 0.5f, pFill);
        }
        Shader dsh = dark ? discDark : discLight;
        t1.set(cx - rad, cy - rad, cx + rad, cy + rad);
        unitFit(dsh, t1);
        pFill.setShader(dsh);
        c.drawCircle(cx, cy, rad, pFill);
        pFill.setShader(null);
    }

    private void drawVolBtn(Canvas c, float cx, float cy, float R, boolean up) {
        int t = up ? T_VUP : T_VDN;
        R *= 1f - 0.07f * press[t];
        disc(c, cx, cy, R, 2.6f * s);
        float ring = 2.4f * s;
        pStroke.setStrokeWidth(ring);
        pStroke.setColor(ink());
        t1.set(cx - R + ring / 2, cy - R + ring / 2, cx + R - ring / 2, cy + R - ring / 2);
        c.drawArc(t1, 0, 360, false, pStroke);
        float g = R * 0.62f;
        float sx = cx - g * 0.36f;                       // speaker, nudged left to make room for the sign
        path.reset();
        path.moveTo(sx - g * 0.50f, cy - g * 0.20f);
        path.lineTo(sx - g * 0.26f, cy - g * 0.20f);
        path.lineTo(sx + g * 0.04f, cy - g * 0.46f);
        path.lineTo(sx + g * 0.04f, cy + g * 0.46f);
        path.lineTo(sx - g * 0.26f, cy + g * 0.20f);
        path.lineTo(sx - g * 0.50f, cy + g * 0.20f);
        path.close();
        pFill.setColor(ink());
        c.drawPath(path, pFill);
        pStroke.setColor(ink());
        pStroke.setStrokeWidth(g * 0.17f);
        float px = cx + g * 0.52f, pr = g * 0.30f;
        c.drawLine(px - pr, cy, px + pr, cy, pStroke);
        if (up) c.drawLine(px, cy - pr, px, cy + pr, pStroke);
    }

    private void drawVolLabel(Canvas c) {
        float a = Math.min(1f, volShow / 0.4f);
        String label = "Volume " + Math.round(vol * 100) + "%";
        tp.setTextSize(14 * s);
        tp.setTypeface(BOLD);
        float w = tp.measureText(label) + 28 * s, h = 28 * s;
        float cx = (vdnCx + vupCx) / 2f, cy = playCy - playRad - 22 * s;
        RectF r = new RectF(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        pFill.setColor(Color.argb((int) (a * (dark ? 190 : 215)), dark ? 20 : 255, dark ? 26 : 255, dark ? 34 : 255));
        c.drawRoundRect(r, h / 2, h / 2, pFill);
        int ink = ink();
        text(c, label, cx, cy + 5 * s, 14 * s, Color.argb((int) (a * 255), Color.red(ink), Color.green(ink), Color.blue(ink)), BOLD, Paint.Align.CENTER);
    }

    /** kind: 0 prev, 1 play, 2 next, 3 pause. */
    private void drawRoundBtn(Canvas c, float cx, float cy, float R, int t, int kind, float prog) {
        float k = 1f - 0.07f * press[t];
        R *= k;
        disc(c, cx, cy, R, 2.6f * s);
        float ring = (kind == 1 || kind == 3) ? 3.2f * s : 2.2f * s;
        pStroke.setStrokeWidth(ring);
        t1.set(cx - R + ring / 2, cy - R + ring / 2, cx + R - ring / 2, cy + R - ring / 2);
        pStroke.setColor(dark ? 0x55FFFFFF : 0x2E000000);
        c.drawArc(t1, 0, 360, false, pStroke);
        pStroke.setColor(ink());
        if (kind == 1 || kind == 3) {
            if (prog > 0) c.drawArc(t1, -90, 360f * prog, false, pStroke);
        } else {
            c.drawArc(t1, 0, 360, false, pStroke);
        }
        float u = R * 0.40f;
        pFill.setColor(ink());
        pStroke.setColor(ink());
        pStroke.setStrokeWidth(u * 0.30f);
        path.reset();
        switch (kind) {
            case 1:  // play
                path.moveTo(cx - u * 0.60f, cy - u * 0.95f);
                path.lineTo(cx + u * 1.00f, cy);
                path.lineTo(cx - u * 0.60f, cy + u * 0.95f);
                path.close();
                c.drawPath(path, pFill);
                c.drawPath(path, pStroke);
                break;
            case 3:  // pause
                c.drawRoundRect(cx - u * 0.80f, cy - u * 0.95f, cx - u * 0.18f, cy + u * 0.95f, u * 0.18f, u * 0.18f, pFill);
                c.drawRoundRect(cx + u * 0.18f, cy - u * 0.95f, cx + u * 0.80f, cy + u * 0.95f, u * 0.18f, u * 0.18f, pFill);
                break;
            case 2:  // next
                path.moveTo(cx - u * 0.85f, cy - u * 0.85f);
                path.lineTo(cx + u * 0.55f, cy);
                path.lineTo(cx - u * 0.85f, cy + u * 0.85f);
                path.close();
                c.drawPath(path, pFill);
                c.drawPath(path, pStroke);
                c.drawRoundRect(cx + u * 0.62f, cy - u * 0.90f, cx + u * 0.95f, cy + u * 0.90f, u * 0.14f, u * 0.14f, pFill);
                break;
            default: // prev
                path.moveTo(cx + u * 0.85f, cy - u * 0.85f);
                path.lineTo(cx - u * 0.55f, cy);
                path.lineTo(cx + u * 0.85f, cy + u * 0.85f);
                path.close();
                c.drawPath(path, pFill);
                c.drawPath(path, pStroke);
                c.drawRoundRect(cx - u * 0.95f, cy - u * 0.90f, cx - u * 0.62f, cy + u * 0.90f, u * 0.14f, u * 0.14f, pFill);
        }
    }

    // ---------------- touch ----------------

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            if (down == T_WALL) { longFired = true; CarView.this.host.resetWallpaper(); }
        }
    };

    private final Runnable volRepeat = new Runnable() {
        @Override public void run() {
            if (down == T_VDN || down == T_VUP) {
                stepVol(down == T_VUP ? 1 : -1);
                handler.postDelayed(this, 140);
            }
        }
    };

    private void stepVol(int dir) {
        vol = CarView.this.host.stepVolume(dir);
        volShow = 1.6f;
    }

    /** Small controls first, big cards last: in the split panel the buttons sit inside the music card. */
    private int hitTest(float x, float y) {
        for (int i = 0; i < NT; i++)
            if (i != T_DEST && i != T_MAPS && i != T_MUSIC && hit[i].contains(x, y)) return i;
        if (hit[T_MAPS].contains(x, y)) return T_MAPS;
        if (hit[T_MUSIC].contains(x, y)) return T_MUSIC;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        fastUntil = System.nanoTime() + 1_500_000_000L;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = -1;
                longFired = false;
                if (!navShown() && hit[T_DEST].contains(x, y)) down = T_DEST;
                else down = hitTest(x, y);
                if (down == T_VDN || down == T_VUP) {          // act on touch-down, then repeat while held
                    stepVol(down == T_VUP ? 1 : -1);
                    handler.postDelayed(volRepeat, 420);
                }
                if (down == T_WALL) handler.postDelayed(longPress, 700);
                return true;
            case MotionEvent.ACTION_UP: {
                handler.removeCallbacks(longPress);
                handler.removeCallbacks(volRepeat);
                int t = down;
                boolean inside = t >= 0 && hit[t].contains(x, y);
                down = -1;
                if (inside && !longFired && t != T_VDN && t != T_VUP) click(t);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                handler.removeCallbacks(volRepeat);
                down = -1;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void click(int t) {
        switch (t) {
            case T_MAPS: host.startDriveLayout(); break;
            case T_DEST: host.askDestination(); break;
            case T_MUSIC:
                if (!npAccess) host.openNotificationAccess();
                else if (panel) host.mediaPlayPause();   // split view: never replace Maps, the card has its own controls
                else host.openApp(MUSIC);
                break;
            case T_PHONE: host.openDialer(); break;
            case T_SET: host.openSettings(); break;
            case T_PREV: host.mediaPrev(); break;
            case T_PLAY: host.mediaPlayPause(); break;
            case T_NEXT: host.mediaNext(); break;
            case T_WALL: host.pickWallpaper(); break;
            case T_SC0: case T_SC0 + 1: case T_SC0 + 2: case T_SC0 + 3: host.openMapsSearch(SC_QUERY[t - T_SC0]); break;
            case T_TOGGLE: startSweep(); break;
        }
    }

    private void startSweep() {
        if (sweepP >= 0 || W == 0) return;
        if (snap != null) snap.recycle();
        snap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        drawAll(new Canvas(snap));        // freeze the current theme
        dark = !dark;
        frostDirty = true;
        host.onTheme(dark);
        sweepP = 0f;
    }
}
