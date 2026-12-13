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
        final boolean hideStatusIcons;
        final boolean disableLockscreenTimeout;
        final boolean disableLockscreenAutoDim;

        State(boolean enabled, boolean powerTakeover, boolean hideStatusIcons,
              boolean disableLockscreenTimeout, boolean disableLockscreenAutoDim) {
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
            this.hideStatusIcons = hideStatusIcons;
            this.disableLockscreenTimeout = disableLockscreenTimeout;
            this.disableLockscreenAutoDim = disableLockscreenAutoDim;
        }
    }

    private static volatile State cached = new State(false, false, true, false, false);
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
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.ENABLED), false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.POWER_TAKEOVER), false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.HIDE_STATUS_ICONS), false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT), false, observer);
                resolver.registerContentObserver(Settings.Global.getUriFor(SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM), false, observer);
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
            // Hide status-bar indicators by default in Transparent Lock, as requested.
            boolean hideIcons = Settings.Global.getInt(resolver, SettingsKeys.HIDE_STATUS_ICONS, 1) == 1;
            boolean disableTimeout = Settings.Global.getInt(resolver, SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT, 1) == 1;
            boolean disableAutoDim = Settings.Global.getInt(resolver, SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM, 1) == 1;

            State previous = cached;
            State next = new State(enabled, enabled && power, hideIcons,
                    enabled && disableTimeout, enabled && disableAutoDim);
            cached = next;
            Log.i(TAG, "CONFIG_SNAPSHOT enabled=" + next.enabled
                    + " powerTakeover=" + next.powerTakeover
                    + " hideStatusIcons=" + next.hideStatusIcons
                    + " disableLockscreenTimeout=" + next.disableLockscreenTimeout
                    + " disableLockscreenAutoDim=" + next.disableLockscreenAutoDim
                    + " processContext=" + context.getPackageName());
            if (!same(previous, next)) {
                Log.i(TAG, "CONFIG_CHANGED enabled=" + next.enabled
                        + " powerTakeover=" + next.powerTakeover
                        + " hideStatusIcons=" + next.hideStatusIcons
                        + " disableLockscreenTimeout=" + next.disableLockscreenTimeout
                        + " disableLockscreenAutoDim=" + next.disableLockscreenAutoDim
                        + " processContext=" + context.getPackageName());
            }
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
        } catch (Throwable error) {
            cached = new State(false, false, true, false, false);
            Log.e(TAG, "Could not read TransparentLock settings; using safe OFF state", error);
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
        }
    }

    private static boolean same(State a, State b) {
        return a.enabled == b.enabled
                && a.powerTakeover == b.powerTakeover
                && a.hideStatusIcons == b.hideStatusIcons
                && a.disableLockscreenTimeout == b.disableLockscreenTimeout
                && a.disableLockscreenAutoDim == b.disableLockscreenAutoDim;
    }

    static State state() {
        if (!observerRegistered) initialize(RuntimeContext.get());
        return cached;
    }

    static boolean enabled() { return state().enabled; }
    static boolean powerTakeover() { return state().powerTakeover; }
    static boolean hideStatusIcons() { return state().hideStatusIcons; }
    static boolean disableLockscreenTimeout() { return state().disableLockscreenTimeout; }
    static boolean disableLockscreenAutoDim() { return state().disableLockscreenAutoDim; }

    private RuntimeConfig() {}
}
