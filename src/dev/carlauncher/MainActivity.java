package dev.carlauncher;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

public class MainActivity extends Activity implements CarView.Host {
    private static final int REQ_WALLPAPER = 7, REQ_LOCATION = 8;
    private static final long WEATHER_EVERY_MS = 15 * 60 * 1000L;

    private CarView view;
    private SharedPreferences prefs;
    private AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastWeather;
    private boolean weatherBusy;
    private MediaController current;
    private boolean weatherKnown, weatherDay = true;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        live = this;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        prefs = getSharedPreferences("carmode", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        view = new CarView(this, this);
        // start in the theme that matches the time of day (manual choice persists until the next sunrise/sunset)
        boolean day = prefs.contains("lastDay") ? prefs.getBoolean("lastDay", true) : hourIsDay();
        if (!prefs.contains("lastDay")) prefs.edit().putBoolean("lastDay", day).putBoolean("dark", !day).apply();
        view.setDark(prefs.getBoolean("dark", !day));
        lastDarkSeen = prefs.getBoolean("dark", !day);
        view.setIcons(Glyphs.mapsPin(), iconBitmap(CarView.MUSIC, null),
                Glyphs.phone(), iconBitmap("com.android.settings", null));
        applyBackground();
        setContentView(view);

        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
    }

    static MainActivity live;   // the live Car Mode screen, if any (the unplug shutdown only runs after a session)
    static boolean resumed;   // true while Car Mode is on screen (the auto-start skips launching then)

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        applyBackground();
        hideSystemUi();
        view.requestApplyInsets();
        view.start();
        handler.post(poll);
        maybeFetchWeather();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (live == this) live = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
        view.stop();
        handler.removeCallbacks(poll);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemUi();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    // ---------------- polling: battery, volume, media, weather ----------------

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            pollBattery();
            NavInfo n = MediaListener.nav;
            if (n != null && android.os.SystemClock.elapsedRealtime() - n.stamp > 120000) n = null;   // Maps stopped updating
            view.setNav(n);
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            view.setVolume01(max > 0 ? audio.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max : 0f);
            pollMedia();
            maybeFetchWeather();
            autoTheme();
            handler.postDelayed(this, 1000);
        }
    };

    private void pollBattery() {
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return;
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean chg = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        view.setBattery(level < 0 ? 0 : Math.round(level * 100f / scale), chg);
    }

    private void pollMedia() {
        boolean access = true;
        MediaController pick = null;
        try {
            MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> l = m.getActiveSessions(new ComponentName(this, MediaListener.class));
            for (MediaController c : l) {
                if (CarView.MUSIC.equals(c.getPackageName())) { pick = c; break; }
            }
            if (pick == null) {
                for (MediaController c : l) {
                    PlaybackState ps = c.getPlaybackState();
                    if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) { pick = c; break; }
                }
            }
            if (pick == null && !l.isEmpty()) pick = l.get(0);
        } catch (SecurityException e) {
            access = false;
        }
        current = pick;
        if (pick == null) {
            view.setNowPlaying(false, access, null, null, null, false, 0, 0);
            return;
        }
        MediaMetadata md = pick.getMetadata();
        PlaybackState ps = pick.getPlaybackState();
        String title = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_TITLE);
        String artist = md == null ? null : md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (artist == null && md != null) artist = md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        Bitmap art = null;
        if (md != null) {
            art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (art == null) art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        }
        boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
        long pos = ps == null ? 0 : ps.getPosition();
        if (ps != null && playing) {
            pos += (long) ((SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
        }
        long dur = md == null ? 0 : md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        view.setNowPlaying(title != null, true, title, artist, art, playing, pos, dur);
    }

    private static boolean hourIsDay() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 6 && h < 18;
    }

    /** Follows sunrise/sunset. A manual toggle sticks until the next day/night change. */
    private void autoTheme() {
        boolean day = weatherKnown ? weatherDay : hourIsDay();
        if (day == prefs.getBoolean("lastDay", day)) return;
        if (view.requestDark(!day)) {
            prefs.edit().putBoolean("lastDay", day).putBoolean("dark", !day).apply();
        }
    }

    private void maybeFetchWeather() {
        if (weatherBusy || SystemClock.elapsedRealtime() - lastWeather < WEATHER_EVERY_MS && lastWeather != 0) return;
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        weatherBusy = true;
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            Location loc = null;
            for (String p : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER}) {
                try {
                    Location l = lm.getLastKnownLocation(p);
                    if (l != null && (loc == null || l.getTime() > loc.getTime())) loc = l;
                } catch (Exception ignored) { }
            }
            if (loc != null) { fetchAt(loc); return; }
            lm.requestSingleUpdate(LocationManager.NETWORK_PROVIDER, new LocationListener() {
                @Override public void onLocationChanged(Location l) { fetchAt(l); }
                @Override public void onStatusChanged(String p, int s, Bundle e) { }
                @Override public void onProviderEnabled(String p) { }
                @Override public void onProviderDisabled(String p) { weatherBusy = false; }
            }, Looper.getMainLooper());
            handler.postDelayed(() -> weatherBusy = false, 30000);
        } catch (Exception e) {
            weatherBusy = false;
            lastWeather = SystemClock.elapsedRealtime() - WEATHER_EVERY_MS + 60000; // retry in a minute
        }
    }

    private void fetchAt(final Location l) {
        new Thread(() -> {
            final Weather w = Weather.fetch(l.getLatitude(), l.getLongitude());
            handler.post(() -> {
                weatherBusy = false;
                if (w != null) {
                    weatherKnown = true;
                    weatherDay = w.day;
                    view.setWeather(w.temp, w.code, w.day);
                    lastWeather = SystemClock.elapsedRealtime();
                } else {
                    lastWeather = SystemClock.elapsedRealtime() - WEATHER_EVERY_MS + 60000;
                }
            });
        }).start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        if (code == REQ_LOCATION) { lastWeather = 0; maybeFetchWeather(); }
    }

    // ---------------- icons ----------------

    /** Adaptive icons: use the foreground layer only, so the glass tile supplies the background. */
    private Bitmap iconBitmap(String pkg, Drawable fallback) {
        try {
            Drawable d = fallback != null ? fallback : getPackageManager().getApplicationIcon(pkg);
            return drawableBitmap(d);
        } catch (Exception e) {
            return null;
        }
    }

    private Bitmap drawableBitmap(Drawable d) {
        int size = 256;
        Drawable use = d;
        if (d instanceof AdaptiveIconDrawable && ((AdaptiveIconDrawable) d).getForeground() != null) {
            use = ((AdaptiveIconDrawable) d).getForeground();
        }
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        use.setBounds(0, 0, size, size);
        use.draw(c);
        return b;
    }

    private Bitmap dialerIcon() {
        try {
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(new Intent(Intent.ACTION_DIAL), 0);
            if (ri != null) return drawableBitmap(ri.loadIcon(getPackageManager()));
        } catch (Exception ignored) { }
        return null;
    }

    // ---------------- CarView.Host ----------------

    @Override public void openApp(String pkg) {
        Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
        if (i == null) { Toast.makeText(this, "App not installed", Toast.LENGTH_SHORT).show(); return; }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    private boolean wantMapsBeside;
    private String pendingDest;

    @Override public void onMultiWindowModeChanged(boolean inMulti, android.content.res.Configuration cfg) {
        super.onMultiWindowModeChanged(inMulti, cfg);
        if (inMulti && wantMapsBeside) {
            wantMapsBeside = false;
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    Intent i = pendingDest != null ? navIntent(pendingDest) : getPackageManager().getLaunchIntentForPackage(CarView.MAPS);
                    pendingDest = null;
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
                        startActivity(i);
                    }
                }
            }, 700);
        }
    }

    private Intent navIntent(String q) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(q) + "&mode=d")).setPackage(CarView.MAPS);
    }

    /** "Where to?": type a place, or tap Home / Work (saved in Car Launcher settings). Starts navigation in Maps. */
    @Override public void askDestination() {
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setHint("Address or place");
        box.setSingleLine(true);
        box.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        final String home = prefs.getString("home", ""), work = prefs.getString("work", "");
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Where to?").setView(box)
                .setPositiveButton("Navigate", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { startNavigation(box.getText().toString().trim()); }
                });
        if (!home.isEmpty()) b.setNeutralButton("Home", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) { startNavigation(home); }
        });
        if (!work.isEmpty()) b.setNegativeButton("Work", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int w) { startNavigation(work); }
        });
        android.app.AlertDialog dlg = b.create();
        box.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(android.widget.TextView v, int a, android.view.KeyEvent e) {
                startNavigation(box.getText().toString().trim());
                return true;
            }
        });
        dlg.show();
        if (home.isEmpty() && work.isEmpty()) Toast.makeText(this, "Tip: save Home and Work in Car Launcher settings", Toast.LENGTH_SHORT).show();
    }

    private void startNavigation(String q) {
        if (q.isEmpty()) return;
        if (isInMultiWindowMode() || !SplitService.isRunning()) {
            Intent i = navIntent(q).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | (isInMultiWindowMode() ? Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT : 0));
            try { startActivity(i); } catch (Exception e) { Toast.makeText(this, "Google Maps isn't available", Toast.LENGTH_SHORT).show(); }
        } else {
            pendingDest = q;           // split first, then Maps opens already navigating
            startDriveLayout();
        }
    }

    /** One tap: Maps on one side, Car Mode on the other. */
    @Override public void startDriveLayout() {
        if (isInMultiWindowMode()) {                     // already split: just put Maps beside us
            Intent i = pendingDest != null ? navIntent(pendingDest) : getPackageManager().getLaunchIntentForPackage(CarView.MAPS);
            pendingDest = null;
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
                startActivity(i);
            }
            return;
        }
        wantMapsBeside = true;
        handler.postDelayed(new Runnable() { @Override public void run() { wantMapsBeside = false; } }, 6000);
        if (!SplitService.begin()) {
            wantMapsBeside = false;
            Toast.makeText(this, "Turn on \"Car Mode split view\" in Accessibility to enable one-tap split", Toast.LENGTH_LONG).show();
            try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Exception e) { openApp(CarView.MAPS); }
            return;
        }
    }

    @Override public void openDialer() {
        startActivity(new Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void openSettings() { openCarSettings(); }

    /** Opens a Maps search; in split-screen it lands in the other half so the layout stays put. */
    @Override public void openMapsSearch(String query) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query)))
                .setPackage(CarView.MAPS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        try { startActivity(i); } catch (Exception e) { openApp(CarView.MAPS); }
    }

    @Override public void openNotificationAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            openApp(CarView.MUSIC);
        }
    }

    /** The wallpaper button and the Settings tile both open Car Launcher settings. */
    @Override public void pickWallpaper() { openCarSettings(); }

    private void openCarSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override public void resetWallpaper() {
        prefs.edit().putInt("bg", CarView.BG_SNOW).apply();
        applyBackground();
        Toast.makeText(this, "Snow drive restored", Toast.LENGTH_SHORT).show();
    }

    private long wallStamp = -1;
    private boolean lastDarkSeen;
    private Bitmap splitStatic;

    /** Reads the background choices saved by the settings screen and hands them to the view. */
    private void applyBackground() {
        if (prefs.contains("dark") && prefs.getBoolean("dark", false) != lastDarkSeen) { lastDarkSeen = prefs.getBoolean("dark", false); view.setDark(lastDarkSeen); }
        File wp = new File(getFilesDir(), "wallpaper.jpg");
        long stamp = wp.exists() ? wp.lastModified() : 0;
        if (stamp != wallStamp) {
            wallStamp = stamp;
            view.setWallpaper(stamp == 0 ? null : BitmapFactory.decodeFile(wp.getAbsolutePath()));
        }
        if (splitStatic == null) {
            try (InputStream in = getAssets().open("split_bg.jpg")) { splitStatic = BitmapFactory.decodeStream(in); }
            catch (Exception ignored) { }
        }
        int bg = prefs.getInt("bg", CarView.BG_SNOW);
        if (bg == CarView.BG_PHOTO && stamp == 0) bg = CarView.BG_SNOW;
        view.setBackgroundMode(bg, prefs.getInt("splitBg", CarView.SPLIT_ART), splitStatic);
    }

    @Override public void onTheme(boolean dark) { prefs.edit().putBoolean("dark", dark).apply(); }

    @Override public float stepVolume(int dir) {
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int next = Math.max(0, Math.min(max, cur + dir));
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
        return max > 0 ? next / (float) max : 0f;
    }

    @Override public void mediaPrev() {
        if (current != null) current.getTransportControls().skipToPrevious(); else key(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    @Override public void mediaNext() {
        if (current != null) current.getTransportControls().skipToNext(); else key(KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    @Override public void mediaPlayPause() {
        if (current != null) {
            PlaybackState ps = current.getPlaybackState();
            if (ps != null && ps.getState() == PlaybackState.STATE_PLAYING) current.getTransportControls().pause();
            else current.getTransportControls().play();
        } else key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    private void key(int code) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
}
