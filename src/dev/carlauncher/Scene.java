package dev.carlauncher;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import java.io.InputStream;
import java.util.Random;

/** The moving-car backdrop: parallax hills and pines, snow ground, speed streaks, a spinning-wheel car. */
class Scene {
    // wheel geometry in the pixels of each car image: x, y, radius (front, rear)
    private static final float[] WHEELS_SNOW = {197, 269, 84, 816, 267, 90};
    private static final float[] WHEELS_FOREST = {168.2f, 244.2f, 69, 771.3f, 244.2f, 69};
    private float[] wh = WHEELS_SNOW;

    static final int SNOW = 0, FOREST = 1;
    private final Bitmap carSnow, carForest, wfSnow, wrSnow, wfForest, wrForest;
    private Bitmap car, wheelF, wheelR;
    private int theme = SNOW;
    private Bitmap hills, pinesMid, pinesNear;
    private int W, H;
    private float s, horizon;

    // scroll offsets (px) and animation
    private float offHills, offMid, offNear, wheelAngle, time;
    static final float GROUND_SPEED = 760f; // px/s the snow moves under the car
    private float speed = 1f;

    // snow particles + ground streaks
    private static final int NP = 90, NS = 28;
    private final float[] px = new float[NP], py = new float[NP], pvy = new float[NP], psz = new float[NP], pvx = new float[NP];
    private final float[] sx = new float[NS], sd = new float[NS], sl = new float[NS];

    private final Paint pLayer = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint pFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pCar = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint pLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private Shader skyDark, skyLight, groundDark, groundLight, fogDark, fogLight, vigTopD, vigTopL, vigBotD, vigBotL, moonGlow;
    private Shader shadowD, shadowL, beam;
    private Shader fSkyDark, fSkyLight, fGroundDark, fGroundLight;
    private float roadScroll;
    private long frameId, pixFrame = -1;
    private Bitmap pix;
    private Canvas pixCanvas;
    private final RectF pixDst = new RectF();
    private final Paint pPix = new Paint();   // no filtering: nearest-neighbour upscale = chunky pixels
    private int pixSize = 6;
    private float cacheCx = -1, cacheBottom = -1, cacheW = -1;
    private final Random rnd = new Random(7);

    Scene(AssetManager am) {
        carSnow = load(am, "car.png");
        carForest = load(am, "car_e30.png");
        wfForest = load(am, "wheel_f_e30.png");
        wrForest = load(am, "wheel_r_e30.png");
        car = carSnow;
        wfSnow = load(am, "wheel_f.png");
        wrSnow = load(am, "wheel_r.png");
        wheelF = wfSnow;
        wheelR = wrSnow;
        pLine.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < NP; i++) respawn(i, true);
    }

    private static Bitmap load(AssetManager am, String name) {
        try (InputStream in = am.open(name)) {
            return BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    float carAspect() { return car.getHeight() / (float) car.getWidth(); }

    /** SNOW = Porsche in the snow, FOREST = white Polo through a green forest. */
    void setTheme(int t) {
        if (t == theme) return;
        theme = t;
        boolean f = t == FOREST;
        car = f ? carForest : carSnow;
        wheelF = f ? wfForest : wfSnow;
        wheelR = f ? wrForest : wrSnow;
        wh = f ? WHEELS_FOREST : WHEELS_SNOW;
        pFill.setAntiAlias(!f); pLine.setAntiAlias(!f); pCar.setAntiAlias(!f);   // hard pixel edges in the retro scene
        cacheCx = -1;
    }

    int theme() { return theme; }

    void resize(int w, int h, float scale, float horizonY) {
        W = w; H = h; s = scale; horizon = horizonY;
        hills = makeHills(W, (int) (H * 0.5f));
        pinesMid = makePines(W, (int) (H * 0.34f), 26, 0.18f * H, 0.30f * H, 11);
        pinesNear = makePines(W, (int) (H * 0.62f), 9, 0.40f * H, 0.60f * H, 23);
        skyDark = new LinearGradient(0, 0, 0, horizon, 0xFF050B16, 0xFF30415C, Shader.TileMode.CLAMP);
        skyLight = new LinearGradient(0, 0, 0, horizon, 0xFFD6E0EA, 0xFFF9FBFD, Shader.TileMode.CLAMP);
        groundDark = new LinearGradient(0, horizon, 0, H, 0xFF3A4A64, 0xFF111A27, Shader.TileMode.CLAMP);
        groundLight = new LinearGradient(0, horizon, 0, H, 0xFFFFFFFF, 0xFFD9E2EA, Shader.TileMode.CLAMP);
        fSkyDark = new LinearGradient(0, 0, 0, horizon, 0xFF03100D, 0xFF1B4030, Shader.TileMode.CLAMP);
        fSkyLight = new LinearGradient(0, 0, 0, horizon, 0xFF86BFE6, 0xFFEAF6EC, Shader.TileMode.CLAMP);
        fGroundDark = new LinearGradient(0, horizon, 0, H, 0xFF244A33, 0xFF0A1710, Shader.TileMode.CLAMP);
        fGroundLight = new LinearGradient(0, horizon, 0, H, 0xFF86C06E, 0xFF4C8C48, Shader.TileMode.CLAMP);
        fogDark = new LinearGradient(0, horizon - 70 * s, 0, horizon + 40 * s,
                new int[]{0x00AFC4E4, 0x40AFC4E4, 0x00AFC4E4}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
        fogLight = new LinearGradient(0, horizon - 70 * s, 0, horizon + 40 * s,
                new int[]{0x00FFFFFF, 0xB0FFFFFF, 0x00FFFFFF}, new float[]{0, 0.55f, 1}, Shader.TileMode.CLAMP);
        vigTopD = new LinearGradient(0, 0, 0, H * 0.20f, 0x88000000, 0x00000000, Shader.TileMode.CLAMP);
        vigTopL = new LinearGradient(0, 0, 0, H * 0.20f, 0x1E405068, 0x00405068, Shader.TileMode.CLAMP);
        vigBotD = new LinearGradient(0, H * 0.78f, 0, H, 0x00000000, 0x99000000, Shader.TileMode.CLAMP);
        vigBotL = new LinearGradient(0, H * 0.78f, 0, H, 0x00405068, 0x28405068, Shader.TileMode.CLAMP);
        moonGlow = new RadialGradient(W * 0.78f, horizon * 0.35f, 150 * s, 0x33BFD4FF, 0x00BFD4FF, Shader.TileMode.CLAMP);
        cacheCx = -1;
        for (int i = 0; i < NP; i++) respawn(i, true);
        for (int i = 0; i < NS; i++) {
            sd[i] = rnd.nextFloat();
            sx[i] = rnd.nextFloat() * W;
            sl[i] = 40 + rnd.nextFloat() * 150;
        }
    }

    // ---- procedural layers (ALPHA_8 silhouettes, tileable horizontally) ----

    private Bitmap makeHills(int lw, int lh) {
        Bitmap b = Bitmap.createBitmap(lw, lh, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(b);
        int[] k = {2, 3, 5, 9};
        float[] amp = {lh * 0.14f, lh * 0.09f, lh * 0.05f, lh * 0.02f};
        float[] ph = {0.4f, 2.1f, 4.0f, 1.3f};
        Path p = new Path();
        p.moveTo(0, lh);
        for (int x = 0; x <= lw; x += 6) {
            float y = lh * 0.50f;
            for (int i = 0; i < k.length; i++) y += amp[i] * Math.sin(2 * Math.PI * k[i] * x / lw + ph[i]);
            p.lineTo(x, y);
        }
        p.lineTo(lw, lh);
        p.close();
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(Color.BLACK);
        c.drawPath(p, pt);
        return b;
    }

    private Bitmap makePines(int lw, int lh, int count, float hMin, float hMax, long seed) {
        Bitmap b = Bitmap.createBitmap(lw, lh, Bitmap.Config.ALPHA_8);
        Canvas c = new Canvas(b);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(Color.BLACK);
        Random r = new Random(seed);
        for (int i = 0; i < count; i++) {
            float x = (i + r.nextFloat() * 0.8f) * lw / count;
            float h = Math.min(lh * 0.96f, hMin + r.nextFloat() * (hMax - hMin));
            float w = h * (0.34f + r.nextFloat() * 0.1f);
            pine(c, pt, x, lh, w, h);
            if (x - w < 0) pine(c, pt, x + lw, lh, w, h);
            if (x + w > lw) pine(c, pt, x - lw, lh, w, h);
        }
        return b;
    }

    private void pine(Canvas c, Paint pt, float cx, float base, float w, float h) {
        c.drawRect(cx - w * 0.05f, base - h * 0.14f, cx + w * 0.05f, base, pt);
        for (int i = 0; i < 5; i++) {
            float top = base - h + i * h * 0.17f;
            float bot = top + h * 0.34f;
            float half = w * (0.30f + 0.17f * i) * 0.5f * 1.4f;
            path.reset();
            path.moveTo(cx, top);
            path.lineTo(cx + half, bot);
            path.lineTo(cx + half * 0.55f, bot - h * 0.025f);
            path.lineTo(cx - half * 0.55f, bot - h * 0.025f);
            path.lineTo(cx - half, bot);
            path.close();
            c.drawPath(path, pt);
        }
    }

    private void respawn(int i, boolean anywhere) {
        px[i] = rnd.nextFloat() * Math.max(W, 1);
        py[i] = anywhere ? rnd.nextFloat() * Math.max(H, 1) : -10;
        float z = 0.35f + rnd.nextFloat() * 0.65f;
        psz[i] = (1.0f + 2.6f * z) * Math.max(s, 1f) * 0.9f;
        pvy[i] = (60 + 140 * z) * Math.max(s, 1f);
        pvx[i] = (GROUND_SPEED * 0.55f * z);
    }

    // ---- animation ----

    void update(float dt, float spd) {
        speed = spd;
        time += dt;
        offHills += dt * 38f * speed;
        offMid += dt * 150f * speed;
        offNear += dt * 380f * speed;
        float gs = GROUND_SPEED * speed;
        roadScroll += gs * dt;
        wheelAngle += dt * (gs / wh[2]) * (180f / (float) Math.PI) * 0.9f;
        frameId++;
        for (int i = 0; i < NP; i++) {
            px[i] += pvx[i] * dt * speed;
            py[i] += pvy[i] * dt;
            if (px[i] > W + 10) px[i] -= W + 20;
            if (py[i] > H + 10) { respawn(i, false); }
        }
        for (int i = 0; i < NS; i++) {
            float depth = 0.25f + 0.75f * sd[i];
            sx[i] += gs * depth * dt;
            if (sx[i] - sl[i] > W) sx[i] = -sl[i] * 0.5f;
        }
    }

    // ---- drawing ----

    private void tile(Canvas c, Bitmap b, float off, float yBottom, int color, int alpha) {
        pLayer.setColor(color);
        pLayer.setAlpha(alpha);
        float bw = b.getWidth();
        float x = (off % bw) - bw;
        float y = yBottom - b.getHeight();
        c.drawBitmap(b, x, y, pLayer);
        c.drawBitmap(b, x + bw, y, pLayer);
        if (x + 2 * bw < W) c.drawBitmap(b, x + 2 * bw, y, pLayer);
    }

    /** carCx/carBottom/carW in pixels. The forest theme is drawn small and scaled up for a pixel-art look. */
    void draw(Canvas c, boolean dark, float carCx, float carBottom, float carW, boolean showCar) {
        if (theme != FOREST) { drawScene(c, dark, carCx, carBottom, carW, showCar); return; }
        pixSize = Math.max(3, Math.round(2.2f * s));
        int pw = (W + pixSize - 1) / pixSize, ph = (H + pixSize - 1) / pixSize;
        if (pix == null || pix.getWidth() != pw || pix.getHeight() != ph) {
            pix = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            pixCanvas = new Canvas(pix);
            pixFrame = -1;
        }
        if (pixFrame != frameId) {     // the main pass and the frosted-glass pass share one render per frame
            pixFrame = frameId;
            pixCanvas.save();
            pixCanvas.scale(1f / pixSize, 1f / pixSize);
            drawScene(pixCanvas, dark, carCx, carBottom, carW, showCar);
            pixCanvas.restore();
        }
        pixDst.set(0, 0, pw * pixSize, ph * pixSize);
        c.drawBitmap(pix, null, pixDst, pPix);
    }

    private void drawScene(Canvas c, boolean dark, float carCx, float carBottom, float carW, boolean showCar) {
        boolean forest = theme == FOREST;
        float carH = carW * carAspect();
        // sky
        pFill.setShader(forest ? (dark ? fSkyDark : fSkyLight) : (dark ? skyDark : skyLight));
        c.drawRect(0, 0, W, horizon + 2, pFill);
        pFill.setShader(null);
        if (dark) {  // faint moon glow
            pFill.setShader(moonGlow);
            c.drawCircle(W * 0.78f, horizon * 0.35f, 150 * s, pFill);
            pFill.setShader(null);
        }
        // far hills, mid pines
        tile(c, hills, offHills, horizon + 8 * s,
                forest ? (dark ? 0xFF14301F : 0xFF9CC79A) : (dark ? 0xFF22344F : 0xFFC3D0DC), 255);
        tile(c, pinesMid, offMid, horizon + 4 * s,
                forest ? (dark ? 0xFF0C2216 : 0xFF5E9A66) : (dark ? 0xFF111E32 : 0xFFA5B6C6), 255);
        // fog band
        pFill.setShader(dark ? fogDark : fogLight);
        c.drawRect(0, horizon - 70 * s, W, horizon + 40 * s, pFill);
        pFill.setShader(null);
        // ground
        pFill.setShader(forest ? (dark ? fGroundDark : fGroundLight) : (dark ? groundDark : groundLight));
        c.drawRect(0, horizon, W, H, pFill);
        pFill.setShader(null);
        // near pines (standing on the ground)
        tile(c, pinesNear, offNear, horizon + (H - horizon) * 0.10f,
                forest ? (dark ? 0xFF061509 : 0xFF2F6B3F) : (dark ? 0xFF0A121E : 0xFF8497AB), dark ? 235 : 200);
        if (forest) drawRoad(c, dark, showCar ? carBottom - carH * 0.20f : horizon + (H - horizon) * 0.45f);
        else drawStreaks(c, dark);
        if (showCar) drawCar(c, dark, carCx, carBottom, carW, carH);
    }

    private void drawStreaks(Canvas c, boolean dark) {
        for (int i = 0; i < NS; i++) {
            float depth = 0.25f + 0.75f * sd[i];
            float y = horizon + 12 * s + (H - horizon - 12 * s) * (float) Math.pow(sd[i], 1.35);
            float len = sl[i] * depth * s * 0.5f;
            pLine.setStrokeWidth((1f + 3f * depth) * s * 0.7f);
            pLine.setColor(dark ? Color.argb((int) (30 + 70 * depth), 200, 220, 255) : Color.argb((int) (40 + 80 * depth), 150, 170, 195));
            c.drawLine(sx[i] - len, y, sx[i], y, pLine);
        }
    }

    /** Asphalt band with a scrolling dashed centre line (forest theme). */
    private void drawRoad(Canvas c, boolean dark, float top) {
        pFill.setColor(dark ? 0xFF161A1E : 0xFF4A4F56);
        c.drawRect(0, top, W, H, pFill);
        pFill.setColor(dark ? 0x40FFFFFF : 0x55FFFFFF);
        c.drawRect(0, top, W, top + 3 * s, pFill);
        float y = top + (H - top) * 0.30f, dash = 78 * s, gap = 64 * s, per = dash + gap;
        pFill.setColor(dark ? 0xAAC9D3A8 : 0xDDFFFFFF);
        float x = (roadScroll % per) - per;
        for (; x < W; x += per) c.drawRoundRect(x, y - 3 * s, x + dash, y + 3 * s, 3 * s, 3 * s, pFill);
    }

    private void drawCar(Canvas c, boolean dark, float carCx, float carBottom, float carW, float carH) {
        boolean forest = theme == FOREST;
        // headlight position as fractions of the car image (the car faces left in both themes)
        float hx = forest ? 0.46f : 0.49f, hy = forest ? 0.40f : 0.30f;
        if (carCx != cacheCx || carBottom != cacheBottom || carW != cacheW) {
            cacheCx = carCx; cacheBottom = carBottom; cacheW = carW;
            shadowD = new RadialGradient(carCx, carBottom, carW * 0.52f, 0xAA000000, 0x00000000, Shader.TileMode.CLAMP);
            shadowL = new RadialGradient(carCx, carBottom, carW * 0.52f, 0x66203040, 0x00000000, Shader.TileMode.CLAMP);
            float lx = carCx - carW * hx, ly = carBottom - carH * hy;
            beam = new LinearGradient(lx, ly, lx - carW * 0.75f, ly, 0x66FFF1C8, 0x00FFF1C8, Shader.TileMode.CLAMP);
        }
        // contact shadow
        pFill.setShader(dark ? shadowD : shadowL);
        c.save();
        c.scale(1f, 0.11f, carCx, carBottom);
        c.drawCircle(carCx, carBottom, carW * 0.52f, pFill);
        c.restore();
        pFill.setShader(null);
        // headlight beam
        if (dark) {
            float lx = carCx - carW * hx, ly = carBottom - carH * hy;
            path.reset();
            path.moveTo(lx, ly - 5 * s);
            path.lineTo(lx - carW * 0.75f, ly - 70 * s);
            path.lineTo(lx - carW * 0.75f, ly + 46 * s);
            path.lineTo(lx, ly + 6 * s);
            path.close();
            pFill.setShader(beam);
            c.drawPath(path, pFill);
            pFill.setShader(null);
        }
        // the car: tiny bob + pitch (snow theme also spins the wheels)
        float bob = (float) Math.sin(time * 9.0) * 0.9f * s * speed + (float) Math.sin(time * 2.3) * 0.8f * s;
        float f = carW / car.getWidth();
        c.save();
        c.translate(carCx, carBottom + bob);
        c.rotate((float) Math.sin(time * 2.3) * 0.12f, 0, 0);
        c.translate(-carW / 2f, -carH);
        rect.set(0, 0, carW, carH);
        c.drawBitmap(car, null, rect, pCar);
        spinWheel(c, wheelF, wh[0] * f, wh[1] * f, wh[2] * f);
        spinWheel(c, wheelR, wh[3] * f, wh[4] * f, wh[5] * f);
        c.restore();
    }

    private void spinWheel(Canvas c, Bitmap wheel, float cx, float cy, float r) {
        rect.set(cx - r, cy - r, cx + r, cy + r);
        c.save();
        c.rotate(wheelAngle, cx, cy);
        pCar.setAlpha(255);
        c.drawBitmap(wheel, null, rect, pCar);
        c.restore();
        c.save();   // second, ghosted copy = cheap motion blur
        c.rotate(wheelAngle + 9f, cx, cy);
        pCar.setAlpha(110);
        c.drawBitmap(wheel, null, rect, pCar);
        c.restore();
        pCar.setAlpha(255);
    }

    /** Foreground snow + vignette, drawn over the car. */
    void drawForeground(Canvas c, boolean dark) {
        boolean forest = theme == FOREST;
        for (int i = 0; i < NP; i++) {
            if (forest && (i & 1) == 1) continue;       // fewer, slower, greener particles: drifting leaves
            float len = pvx[i] * 0.022f * speed;
            if (forest) {
                pFill.setColor(dark ? 0xFF8DC36B : (i % 3 == 0 ? 0xFFD9B84A : 0xFF5F9E4B));
                float q = pixSize * (psz[i] > 3 * s ? 2 : 1);
                float lx = Math.round(px[i] / pixSize) * pixSize, ly = Math.round(py[i] / pixSize) * pixSize;
                c.drawRect(lx, ly, lx + q, ly + q, pFill);
                continue;
            }
            else { pLine.setColor(dark ? 0xCCFFFFFF : 0xFFFFFFFF); pLine.setStrokeWidth(psz[i]); pLine.setAlpha(dark ? 215 : 235); }
            c.drawLine(px[i] - len, py[i] - pvy[i] * 0.02f, px[i], py[i], pLine);
        }
        pFill.setShader(dark ? vigTopD : vigTopL);
        c.drawRect(0, 0, W, H * 0.20f, pFill);
        pFill.setShader(dark ? vigBotD : vigBotL);
        c.drawRect(0, H * 0.78f, W, H, pFill);
        pFill.setShader(null);
    }
}
