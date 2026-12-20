package dev.carlauncher;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.OrientationEventListener;
import android.view.accessibility.AccessibilityEvent;

/**
 * Sets up "Maps on one side, Car Mode on the other".
 * Flow: open Maps -> when Maps is on screen press the system split-screen action ->
 * open Car Mode into the other half. Only reads which app's window just opened.
 *
 * Also opens Car Mode by itself when the phone is plugged in and held on its side (see the
 * auto-start section). The tilt sensor is only listened to while a charger is connected.
 */
public class SplitService extends AccessibilityService {
    private static SplitService instance;
    private static final int IDLE = 0, WAIT_MAPS = 1, BUSY = 2;

    private final Handler h = new Handler(Looper.getMainLooper());
    private int phase = IDLE;
    private long deadline;

    static boolean isRunning() { return instance != null; }

    /** Called by MainActivity. Returns false if the service is not enabled. */
    static boolean begin() {
        SplitService s = instance;
        if (s == null) return false;
        s.start();
        return true;
    }

    /** Car Mode is on screen: press split. Car Mode then opens Maps beside itself (see MainActivity). */
    private void start() {
        performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN);
    }

    @Override protected void onServiceConnected() { instance = this; startAutoWatch(); }

    @Override public boolean onUnbind(Intent i) {
        if (instance == this) instance = null;
        stopAutoWatch();
        return super.onUnbind(i);
    }

    // ---- auto-start: charger connected + phone on its side -> open Car Mode ----

    private static final String TAG = "CarAuto";
    private boolean plugged, sideways, lastCond, pending, watching;
    private OrientationEventListener tilt;

    private final BroadcastReceiver watcher = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_POWER_CONNECTED.equals(a)) { plugged = true; syncTilt(); evaluate(); }
            else if (Intent.ACTION_POWER_DISCONNECTED.equals(a)) { plugged = false; syncTilt(); evaluate(); }
            else if (pending && lastCond && ready()) { pending = false; launch(); }   // screen on / unlocked
        }
    };

    private void startAutoWatch() {
        if (watching) return;
        watching = true;
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        plugged = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(watcher, f);
        tilt = new OrientationEventListener(this) {
            @Override public void onOrientationChanged(int o) {
                if (o == ORIENTATION_UNKNOWN) return;               // lying flat: keep the last answer
                int d = Math.min(Math.abs(o - 90), Math.abs(o - 270));
                boolean now = sideways ? d <= 45 : d <= 20;         // easy to stay, deliberate to enter
                if (now != sideways) { sideways = now; evaluate(); }
            }
        };
        syncTilt();
        lastCond = false;                                           // starting the service never launches anything
    }

    private void stopAutoWatch() {
        if (!watching) return;
        watching = false;
        try { unregisterReceiver(watcher); } catch (Exception ignored) { }
        if (tilt != null) tilt.disable();
    }

    /** The accelerometer is only on while a charger is connected. */
    private void syncTilt() {
        if (tilt == null) return;
        if (plugged && tilt.canDetectOrientation()) tilt.enable();
        else { tilt.disable(); sideways = false; }
    }

    private void evaluate() {
        boolean on = getSharedPreferences("carmode", MODE_PRIVATE).getBoolean("autoStart", true);
        boolean cond = on && plugged && sideways;
        if (cond && !lastCond) {                                    // only on the moment it becomes true
            Log.d(TAG, "plugged in and sideways");
            if (!MainActivity.resumed) { if (ready()) launch(); else pending = true; }
        }
        if (!cond) pending = false;
        lastCond = cond;
    }

    private boolean ready() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        KeyguardManager km = (KeyguardManager) getSystemService(Context.KEYGUARD_SERVICE);
        return pm.isInteractive() && !km.isKeyguardLocked();
    }

    private void launch() {
        Log.d(TAG, "opening Car Mode");
        startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override public void onInterrupt() { }

    private void relaunchCarMode(boolean adjacent) {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | (adjacent ? Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT : 0));
        startActivity(i);
    }
}
