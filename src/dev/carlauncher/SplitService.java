package dev.carlauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;

/**
 * Sets up "Maps on one side, Car Mode on the other".
 * Flow: open Maps -> when Maps is on screen press the system split-screen action ->
 * open Car Mode into the other half. Only reads which app's window just opened.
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

    @Override protected void onServiceConnected() { instance = this; }

    @Override public boolean onUnbind(Intent i) {
        if (instance == this) instance = null;
        return super.onUnbind(i);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }

    @Override public void onInterrupt() { }

    private void relaunchCarMode(boolean adjacent) {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | (adjacent ? Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT : 0));
        startActivity(i);
    }
}
