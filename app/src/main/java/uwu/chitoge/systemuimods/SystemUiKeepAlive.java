package uwu.chitoge.systemuimods;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;
import android.util.Log;

/**
 * Keeps the application CPU scheduler active while Transparent Lock is showing
 * and the physical display is off. Uses the public PowerManager API from the
 * SystemUI process; it does not call back into PowerManagerService internals.
 */
final class SystemUiKeepAlive {
    private static final String TAG = "TransparentLock";
    private static final String WAKE_LOCK_TAG = "TransparentLock:ScreenOffKeepAlive";

    private static volatile boolean initialized;
    private static volatile boolean screenOff;
    private static volatile PowerManager.WakeLock wakeLock;
    private static volatile Context appContext;
    private static BroadcastReceiver receiver;

    // The legacy two-argument overload is used only on API 29-32. API 33+
    // registers with RECEIVER_NOT_EXPORTED explicitly.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    static void initialize(Context context) {
        if (context == null || initialized) return;
        synchronized (SystemUiKeepAlive.class) {
            if (initialized) return;
            try {
                Context app = context.getApplicationContext();
                appContext = app != null ? app : context;
                PowerManager power = (PowerManager) appContext.getSystemService(Context.POWER_SERVICE);
                if (power == null) {
                    Log.w(TAG, "KEEPALIVE_INIT_FAILED reason=power_manager_unavailable");
                    return;
                }
                PowerManager.WakeLock lock = power.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG);
                lock.setReferenceCounted(false);
                wakeLock = lock;
                screenOff = !power.isInteractive();

                IntentFilter filter = new IntentFilter();
                filter.addAction(Intent.ACTION_SCREEN_OFF);
                filter.addAction(Intent.ACTION_SCREEN_ON);
                filter.addAction(Intent.ACTION_USER_PRESENT);
                receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ignored, Intent intent) {
                        if (intent == null) return;
                        String action = intent.getAction();
                        if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                            screenOff = true;
                            Log.i(TAG, "DISPLAY_STATE screen=OFF");
                        } else if (Intent.ACTION_SCREEN_ON.equals(action)
                                || Intent.ACTION_USER_PRESENT.equals(action)) {
                            screenOff = false;
                            Log.i(TAG, "DISPLAY_STATE screen=ON action=" + action);
                        }
                        update("broadcast:" + action);
                    }
                };

                if (Build.VERSION.SDK_INT >= 33) {
                    appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
                } else {
                    appContext.registerReceiver(receiver, filter);
                }
                initialized = true;
                Log.i(TAG, "KEEPALIVE_INITIALIZED screenOff=" + screenOff
                        + " receiver=screen_on,screen_off,user_present");
                update("initialize");
            } catch (Throwable error) {
                Log.e(TAG, "KEEPALIVE_INIT_FAILED", error);
                releaseLocked("init_failed");
            }
        }
    }

    static void update(String reason) {
        if (!initialized) {
            Context context = RuntimeContext.get();
            if (context != null) initialize(context);
        }
        PowerManager.WakeLock lock = wakeLock;
        if (!initialized || lock == null) return;
        boolean shouldHold = RuntimeConfig.enabled()
                && SystemUiDecorationController.isKeyguardUiShowing()
                && screenOff;
        try {
            if (shouldHold && !lock.isHeld()) {
                lock.acquire();
                Log.i(TAG, "KEEPALIVE_ACQUIRED reason=" + reason);
            } else if (!shouldHold && lock.isHeld()) {
                lock.release();
                Log.i(TAG, "KEEPALIVE_RELEASED reason=" + reason);
            }
        } catch (Throwable error) {
            Log.e(TAG, "KEEPALIVE_UPDATE_FAILED reason=" + reason, error);
        }
    }

    private static void releaseLocked(String reason) {
        try {
            PowerManager.WakeLock lock = wakeLock;
            if (lock != null && lock.isHeld()) lock.release();
            Log.i(TAG, "KEEPALIVE_RELEASED reason=" + reason);
        } catch (Throwable error) {
            Log.w(TAG, "KEEPALIVE_RELEASE_FAILED reason=" + reason, error);
        }
    }

    private SystemUiKeepAlive() {}
}
