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

        State(boolean enabled, boolean powerTakeover) {
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
        }
    }

    private static volatile State cached = new State(false, false);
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
                observerRegistered = true;
                Log.i(TAG, "Settings observer registered in " + context.getPackageName());
            } catch (Throwable error) {
                // Keep the last readable state. A later state() call retries registration.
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
            boolean enabled = Settings.Global.getInt(
                    context.getContentResolver(), SettingsKeys.ENABLED, 0) == 1;
            boolean power = Settings.Global.getInt(
                    context.getContentResolver(), SettingsKeys.POWER_TAKEOVER, 0) == 1;
            State previous = cached;
            State next = new State(enabled, enabled && power);
            cached = next;
            if (previous.enabled != next.enabled || previous.powerTakeover != next.powerTakeover) {
                Log.i(TAG, "Config changed enabled=" + next.enabled
                        + " powerTakeover=" + next.powerTakeover
                        + " processContext=" + context.getPackageName());
            }
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
        } catch (Throwable error) {
            cached = new State(false, false);
            Log.e(TAG, "Could not read TransparentLock settings; using OFF", error);
            if (observerRegistered) SystemUiDecorationController.onConfigChanged();
        }
    }

    static State state() {
        if (!observerRegistered) initialize(RuntimeContext.get());
        return cached;
    }

    static boolean enabled() {
        return state().enabled;
    }

    static boolean powerTakeover() {
        return state().powerTakeover;
    }

    private RuntimeConfig() {}
}
