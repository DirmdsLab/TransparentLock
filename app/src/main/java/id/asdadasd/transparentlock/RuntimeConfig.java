package id.asdadasd.transparentlock;

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

final class RuntimeConfig {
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
            } catch (Throwable error) {
                // Keep the last readable state. A later state() call retries registration.
                observer = null;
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
            cached = new State(enabled, enabled && power);
        } catch (Throwable ignored) {
            cached = new State(false, false);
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
