package dev.carlauncher;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What Google Maps' navigation notification says: next manoeuvre, distance to it, and the trip summary. */
final class NavInfo {
    static final int STRAIGHT = 0, LEFT = 1, RIGHT = 2, SLIGHT_L = 3, SLIGHT_R = 4, SHARP_L = 5, SHARP_R = 6,
            UTURN = 7, ROUNDABOUT = 8, ARRIVE = 9;

    final int turn;
    final String dist;    // "1.2 km", "300 m" (may be empty)
    final String instr;   // "Turn left onto NH 66"
    final String trip;    // "12 min · 8.4 km" (may be empty)
    final long stamp;

    NavInfo(int turn, String dist, String instr, String trip, long stamp) {
        this.turn = turn; this.dist = dist; this.instr = instr; this.trip = trip; this.stamp = stamp;
    }

    private static final Pattern DIST = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*(km|m|mi|ft|yd)\\b", Pattern.CASE_INSENSITIVE);

    /** Returns null when the notification does not look like a navigation step. */
    static NavInfo parse(CharSequence title, CharSequence text, CharSequence sub, long now) {
        String t = title == null ? "" : title.toString().trim();
        String x = text == null ? "" : text.toString().trim();
        String s = sub == null ? "" : sub.toString().trim();
        String all = (t + " | " + x).toLowerCase(Locale.ROOT);

        String dist = "";
        Matcher m = DIST.matcher(t);
        boolean inTitle = m.find();
        if (!inTitle) { m = DIST.matcher(x); if (!m.find()) m = null; }
        if (m != null) dist = m.group(1).replace(',', '.') + " " + m.group(2).toLowerCase(Locale.ROOT);

        int turn = classify(all);
        if (turn < 0) {
            if (dist.isEmpty()) return null;      // nothing we can show
            turn = STRAIGHT;
        }
        // the instruction is whichever line is not just a distance
        String instr = !x.isEmpty() && !DIST.matcher(x).replaceAll("").trim().isEmpty() && !x.equals(t) ? x : t;
        if (inTitle && DIST.matcher(t).replaceAll("").trim().length() < 2 && !x.isEmpty()) instr = x;
        // Maps sends "53 min \u00B7 30 km \u00B7 8:20 pm ETA"; the ETA part does not fit on the card
        String[] parts = s.split("\\s*\u00B7\\s*");
        if (parts.length >= 3 && parts[parts.length - 1].toLowerCase(Locale.ROOT).contains("eta")) {
            s = parts[0] + " \u00B7 " + parts[1];
        }
        return new NavInfo(turn, dist, instr, s, now);
    }

    /** -1 when no manoeuvre words are present. */
    static int classify(String s) {
        if (s.contains("u-turn") || s.contains("u turn") || s.contains("uturn")) return UTURN;
        if (s.contains("roundabout") || s.contains("traffic circle") || s.contains("rotary")) return ROUNDABOUT;
        if (s.contains("arrive") || s.contains("destination") || s.contains("you have reached")) return ARRIVE;
        boolean left = s.contains("left"), right = s.contains("right");
        if (left == right && (left || right)) { /* both words: ambiguous, fall through to straight */ }
        if (s.contains("sharp") && left && !right) return SHARP_L;
        if (s.contains("sharp") && right && !left) return SHARP_R;
        if ((s.contains("slight") || s.contains("bear") || s.contains("keep") || s.contains("fork")) && left && !right) return SLIGHT_L;
        if ((s.contains("slight") || s.contains("bear") || s.contains("keep") || s.contains("fork")) && right && !left) return SLIGHT_R;
        if (left && !right) return LEFT;
        if (right && !left) return RIGHT;
        if (s.contains("continue") || s.contains("straight") || s.contains("head ") || s.contains("merge")) return STRAIGHT;
        return -1;
    }
}
