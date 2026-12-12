package uwu.chitoge.systemuimods;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

final class RuntimeConfig {
    private static final String TAG = "TransparentLock";

    static final class State {
        final boolean enabled;
        final boolean powerTakeover;
        final boolean disableLockscreenTimeout;
        final boolean disableLockscreenAutoDim;

        State(boolean enabled, boolean powerTakeover,
                boolean disableLockscreenTimeout, boolean disableLockscreenAutoDim) {
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
            this.disableLockscreenTimeout = disableLockscreenTimeout;
            this.disableLockscreenAutoDim = disableLockscreenAutoDim;
        }
    }

    // The two lockscreen-preservation settings default to ON for an existing install.
    private static volatile State cached = new State(false, false, true, true);
    private static volatile boolean observerRegistered;
    private static ContentObserver observer;

    static void initialize(Context context) {
        if (context == null || observerRegistered) return;
        synchronized (RuntimeConfig.class) {
            if (observerRegistered) return;
            RuntimeContext.set(context);
            refresh(context);
            try {
                Handler handler = null;
                try {
                    Looper mainLooper = Looper.getMainLooper();
                    if (mainLooper != null) handler = new Handler(mainLooper);
                } catch (Throwable ignored) {}

                observer = new ContentObserver(handler) {
                    @Override
                    public void onChange(boolean selfChange, Uri uri) {
                        refresh(context);
                    }

                    @Override
                    public void onChange(boolean selfChange) {
                        refresh(context);
                    }
                };
                ContentResolver resolver = context.getContentResolver();
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.ENABLED),
                        false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.POWER_TAKEOVER),
                        false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT),
                        false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM),
                        false, observer);
                observerRegistered = true;
                Log.i(TAG, "Settings observer registered in " + context.getPackageName());
            } catch (Throwable error) {
                observer = null;
                Log.e(TAG, "Settings observer registration failed", error);
            }
        }
    }

    static void refreshNow() {
        Context context = RuntimeContext.get();
        if (context != null) refresh(context);
    }

    private static void refresh(Context context) {
        try {
            ContentResolver resolver = context.getContentResolver();
            boolean enabled = Settings.Global.getInt(resolver, SettingsKeys.ENABLED, 0) == 1;
            boolean power = Settings.Global.getInt(resolver, SettingsKeys.POWER_TAKEOVER, 0) == 1;
            boolean disableTimeout = Settings.Global.getInt(
                    resolver, SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT, 1) == 1;
            boolean disableAutoDim = Settings.Global.getInt(
                    resolver, SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM, 1) == 1;

            State previous = cached;
            State next = new State(enabled, enabled && power, disableTimeout, disableAutoDim);
            cached = next;
            if (previous.enabled != next.enabled
                    || previous.powerTakeover != next.powerTakeover
                    || previous.disableLockscreenTimeout != next.disableLockscreenTimeout
                    || previous.disableLockscreenAutoDim != next.disableLockscreenAutoDim) {
                Log.i(TAG, "Config changed enabled=" + next.enabled
                        + " powerTakeover=" + next.powerTakeover
                        + " disableLockscreenTimeout=" + next.disableLockscreenTimeout
                        + " disableLockscreenAutoDim=" + next.disableLockscreenAutoDim
                        + " processContext=" + context.getPackageName());
            }
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
            PowerContinuityController.onConfigChanged();
        } catch (Throwable error) {
            cached = new State(false, false, true, true);
            Log.e(TAG, "Could not read TransparentLock settings; using OFF", error);
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
            PowerContinuityController.onConfigChanged();
        }
    }

    static State state() {
        if (!observerRegistered) initialize(RuntimeContext.get());
        return cached;
    }

    static boolean enabled() { return state().enabled; }
    static boolean powerTakeover() { return state().powerTakeover; }
    static boolean disableLockscreenTimeout() { return state().disableLockscreenTimeout; }
    static boolean disableLockscreenAutoDim() { return state().disableLockscreenAutoDim; }

    private RuntimeConfig() {}
}
