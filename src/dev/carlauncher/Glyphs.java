package dev.carlauncher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.SweepGradient;

/** Self-drawn glyphs, sized like an adaptive-icon foreground (content lives in the central 2/3). */
final class Glyphs {
    private static final int S = 256;

    private Glyphs() { }

    static Bitmap mapsPin() {
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Path pin = new Path();
        pin.addCircle(128, 106, 54, Path.Direction.CW);
        Path tip = new Path();
        tip.moveTo(128 - 46, 106 + 24);
        tip.quadTo(128 - 18, 106 + 52, 128, 206);
        tip.quadTo(128 + 18, 106 + 52, 128 + 46, 106 + 24);
        tip.close();
        pin.op(tip, Path.Op.UNION);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        SweepGradient g = new SweepGradient(128, 106, new int[]{0xFF4285F4, 0xFF34A853, 0xFFFBBC04, 0xFFEA4335, 0xFF4285F4}, null);
        Matrix m = new Matrix();
        m.postRotate(-40, 128, 106);
        g.setLocalMatrix(m);
        p.setShader(g);
        c.drawPath(pin, p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        c.drawCircle(128, 106, 21, p);
        return b;
    }

    /** Material "call" handset, parsed from its SVG path data. */
    static Bitmap phone() {
        Bitmap b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Path p = parse("M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57"
                + ".55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57"
                + ".11.35.03.74-.25 1.02l-2.2 2.2z");
        Matrix m = new Matrix();
        float k = 118f / 24f;
        m.postScale(k, k);
        m.postTranslate(128 - 12 * k, 128 - 12 * k);
        p.transform(m);
        Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        pt.setColor(Color.WHITE);
        c.drawPath(p, pt);
        return b;
    }

    /** Minimal SVG path parser: M m L l H h V v C c Z z. */
    static Path parse(String d) {
        Path path = new Path();
        float x = 0, y = 0, sx = 0, sy = 0;
        int i = 0, n = d.length();
        char cmd = 'M';
        float[] a = new float[6];
        while (i < n) {
            char ch = d.charAt(i);
            if (Character.isLetter(ch)) { cmd = ch; i++; if (cmd == 'z' || cmd == 'Z') { path.close(); x = sx; y = sy; } continue; }
            if (ch == ' ' || ch == ',') { i++; continue; }
            int need = "mMlL".indexOf(cmd) >= 0 ? 2 : "hHvV".indexOf(cmd) >= 0 ? 1 : 6;
            for (int k = 0; k < need; k++) {
                while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
                int j = i;
                if (j < n && (d.charAt(j) == '-' || d.charAt(j) == '+')) j++;
                boolean dot = false;
                while (j < n) {
                    char q = d.charAt(j);
                    if (q >= '0' && q <= '9') j++;
                    else if (q == '.' && !dot) { dot = true; j++; }
                    else break;
                }
                a[k] = Float.parseFloat(d.substring(i, j));
                i = j;
            }
            boolean rel = Character.isLowerCase(cmd);
            switch (Character.toUpperCase(cmd)) {
                case 'M': x = rel ? x + a[0] : a[0]; y = rel ? y + a[1] : a[1]; path.moveTo(x, y); sx = x; sy = y; cmd = rel ? 'l' : 'L'; break;
                case 'L': x = rel ? x + a[0] : a[0]; y = rel ? y + a[1] : a[1]; path.lineTo(x, y); break;
                case 'H': x = rel ? x + a[0] : a[0]; path.lineTo(x, y); break;
                case 'V': y = rel ? y + a[0] : a[0]; path.lineTo(x, y); break;
                case 'C':
                    if (rel) path.rCubicTo(a[0], a[1], a[2], a[3], a[4], a[5]);
                    else path.cubicTo(a[0], a[1], a[2], a[3], a[4], a[5]);
                    x = rel ? x + a[4] : a[4]; y = rel ? y + a[5] : a[5];
                    break;
                default: break;
            }
        }
        return path;
    }
}
