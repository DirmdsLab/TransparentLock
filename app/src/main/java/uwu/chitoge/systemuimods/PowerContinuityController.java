package uwu.chitoge.systemuimods;

import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/** Best-effort CPU continuity while the panel is off under TransparentLock. */
final class PowerContinuityController {
    private static final String TAG = "TransparentLock";
    // Safety cap: release automatically if a wake event is missed.
    private static final long MAX_HOLD_MS = 2L * 60L * 60L * 1000L;
    private static PowerManager.WakeLock partialWakeLock;

    static synchronized void acquireForScreenOff() {
        if (!RuntimeConfig.enabled() || !SystemServerState.isKeyguardShowing()) return;
        try {
            Context context = RuntimeContext.get();
            if (context == null) {
                Log.w(TAG, "CPU continuity: no system context; skipping partial wake lock");
                return;
            }
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (powerManager == null) return;
            if (partialWakeLock == null) {
                partialWakeLock = powerManager.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, "TransparentLock:MediaContinuity");
                partialWakeLock.setReferenceCounted(false);
            }
            if (!partialWakeLock.isHeld()) {
                partialWakeLock.acquire(MAX_HOLD_MS);
                Log.i(TAG, "CPU continuity partial wake lock acquired (2-hour safety cap)");
            }
        } catch (Throwable error) {
            Log.e(TAG, "Could not acquire CPU continuity wake lock", error);
        }
    }

    static synchronized void release() {
        try {
            if (partialWakeLock != null && partialWakeLock.isHeld()) {
                partialWakeLock.release();
                Log.i(TAG, "CPU continuity partial wake lock released");
            }
        } catch (Throwable error) {
            Log.w(TAG, "Could not release CPU continuity wake lock", error);
        }
    }

    static void onConfigChanged() {
        if (!RuntimeConfig.enabled() || !SystemServerState.isKeyguardShowing()) {
            release();
            return;
        }
        refreshLockscreenPowerPolicy();
    }

    static void onKeyguardShown() {
        refreshLockscreenPowerPolicy();
    }

    private static void refreshLockscreenPowerPolicy() {
        if (!RuntimeConfig.enabled() || !SystemServerState.isKeyguardShowing()) return;
        try {
            Context context = RuntimeContext.get();
            if (context == null) return;
            PowerManager powerManager = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (powerManager != null && powerManager.isInteractive()) {
                // Nudge PowerManagerService to recompute the new timeout/dim policy immediately.
                // System-server has DEVICE_POWER permission; calls from other processes are caught.
                java.lang.reflect.Method userActivity = Reflect.findMethod(
                        powerManager.getClass(), "userActivity", 3);
                if (userActivity != null) {
                    userActivity.invoke(powerManager, SystemClock.uptimeMillis(), 0, 0);
                }
            }
        } catch (Throwable error) {
            Log.d(TAG, "Could not refresh lockscreen power policy immediately", error);
        }
    }

    private PowerContinuityController() {}
}
