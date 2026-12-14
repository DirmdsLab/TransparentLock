package uwu.chitoge.systemuimods;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

final class RuntimeConfig {
    private static final String TAG = "TransparentLock";
    static final String ACTION_CONFIG_CHANGED =
            "uwu.chitoge.systemuimods.action.CONFIG_CHANGED";
    private static final String SYSTEM_UI_PACKAGE = "com.android.systemui";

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
    private static volatile boolean initialRefreshDone;
    private static volatile boolean configReceiverRegistered;
    private static volatile boolean bootReceiverRegistered;
    private static ContentObserver observer;
    private static BroadcastReceiver configReceiver;
    private static BroadcastReceiver bootReceiver;

    static void initialize(Context context) {
        if (context == null) {
            Log.w(TAG, "CONFIG_INIT_DEFERRED context=null; waiting for SystemUI view/application context");
            return;
        }
        synchronized (RuntimeConfig.class) {
            RuntimeContext.set(context);
            boolean isSystemUi = SYSTEM_UI_PACKAGE.equals(context.getPackageName());
            if (observerRegistered && initialRefreshDone
                    && (!isSystemUi || (configReceiverRegistered && bootReceiverRegistered))) {
                return;
            }
            BootSessionManager.resetMasterSwitchIfNewBoot(context, "initialize");
            if (!observerRegistered) registerSettingsObserver(context);
            if (isSystemUi) registerSystemUiReceivers(context);
            if (!initialRefreshDone || !observerRegistered) {
                refresh(context, "initialize", false);
                initialRefreshDone = true;
            }
        }
    }

    private static void registerSettingsObserver(Context context) {
        try {
            Looper main = Looper.getMainLooper();
            Handler handler = main == null ? null : new Handler(main);
            observer = new ContentObserver(handler) {
                @Override
                public void onChange(boolean selfChange, Uri uri) {
                    refresh(context, "settings_observer:" + uri, true);
                }

                @Override
                public void onChange(boolean selfChange) {
                    refresh(context, "settings_observer", true);
                }
            };
            // Observe the whole Global namespace. Some vendor SettingsProvider builds
            // do not consistently notify observers registered against individual keys.
            context.getContentResolver().registerContentObserver(
                    Settings.Global.CONTENT_URI, true, observer);
            observerRegistered = true;
            Log.i(TAG, "CONFIG_OBSERVER_REGISTERED package=" + context.getPackageName()
                    + " uri=" + Settings.Global.CONTENT_URI);
        } catch (Throwable error) {
            observer = null;
            observerRegistered = false;
            Log.e(TAG, "CONFIG_OBSERVER_REGISTER_FAILED package=" + context.getPackageName(), error);
        }
    }

    // The two-argument overload is retained only for API 29-32, where the
    // exported-state overload does not exist. API 33+ always supplies an
    // explicit RECEIVER_EXPORTED flag because ADB/root and the control app
    // must be able to request a SystemUI refresh.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void registerSystemUiReceivers(Context context) {
        if (!configReceiverRegistered) {
            try {
                configReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ignored, Intent intent) {
                        Log.i(TAG, "CONFIG_BROADCAST_RECEIVED action="
                                + (intent == null ? "null" : intent.getAction()));
                        refresh(context, "explicit_config_broadcast", true);
                    }
                };
                IntentFilter filter = new IntentFilter(ACTION_CONFIG_CHANGED);
                if (Build.VERSION.SDK_INT >= 33) {
                    context.registerReceiver(configReceiver, filter, Context.RECEIVER_EXPORTED);
                } else {
                    context.registerReceiver(configReceiver, filter);
                }
                configReceiverRegistered = true;
                Log.i(TAG, "CONFIG_BROADCAST_RECEIVER_REGISTERED");
            } catch (Throwable error) {
                Log.e(TAG, "CONFIG_BROADCAST_RECEIVER_REGISTER_FAILED", error);
            }
        }

        if (!bootReceiverRegistered) {
            try {
                bootReceiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ignored, Intent intent) {
                        Log.i(TAG, "BOOT_COMPLETED_RECEIVED");
                        BootSessionManager.resetMasterSwitchIfNewBoot(context, "boot_completed_receiver");
                        refresh(context, "boot_completed", true);
                    }
                };
                IntentFilter filter = new IntentFilter(Intent.ACTION_BOOT_COMPLETED);
                if (Build.VERSION.SDK_INT >= 33) {
                    context.registerReceiver(bootReceiver, filter, Context.RECEIVER_EXPORTED);
                } else {
                    context.registerReceiver(bootReceiver, filter);
                }
                bootReceiverRegistered = true;
                Log.i(TAG, "BOOT_COMPLETED_RECEIVER_REGISTERED");
            } catch (Throwable error) {
                Log.e(TAG, "BOOT_COMPLETED_RECEIVER_REGISTER_FAILED", error);
            }
        }
    }

    static void refreshNow() {
        Context context = RuntimeContext.get();
        if (context != null) refresh(context, "refresh_now", true);
        else Log.w(TAG, "CONFIG_REFRESH_NOW_SKIPPED context=null");
    }

    private static void refresh(Context context, String source, boolean notifyUi) {
        if (context == null) return;
        try {
            BootSessionManager.resetMasterSwitchIfNewBoot(context, source);
            ContentResolver resolver = context.getContentResolver();
            boolean bootCompleted = BootSessionManager.isBootCompleted();
            boolean bootSessionReady = BootSessionManager.isCurrentBootMarked(context);
            boolean storedEnabled = Settings.Global.getInt(resolver, SettingsKeys.ENABLED, 0) == 1;
            // Never apply a persisted ON state during boot. The master switch is a
            // deliberate per-boot opt-in and is enabled only by the user's Control App action.
            boolean enabled = bootCompleted && bootSessionReady && storedEnabled;
            boolean power = Settings.Global.getInt(resolver, SettingsKeys.POWER_TAKEOVER, 0) == 1;
            boolean hideIcons = Settings.Global.getInt(resolver, SettingsKeys.HIDE_STATUS_ICONS, 1) == 1;
            boolean disableTimeout = Settings.Global.getInt(resolver, SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT, 1) == 1;
            boolean disableAutoDim = Settings.Global.getInt(resolver, SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM, 1) == 1;

            State previous = cached;
            State next = new State(enabled, enabled && power, hideIcons,
                    enabled && disableTimeout, enabled && disableAutoDim);
            cached = next;
            boolean changed = !same(previous, next);
            Log.i(TAG, "CONFIG_SNAPSHOT source=" + source
                    + " bootCompleted=" + bootCompleted
                    + " bootSessionReady=" + bootSessionReady
                    + " storedEnabled=" + storedEnabled
                    + " enabled=" + next.enabled
                    + " powerTakeover=" + next.powerTakeover
                    + " hideStatusIcons=" + next.hideStatusIcons
                    + " disableLockscreenTimeout=" + next.disableLockscreenTimeout
                    + " disableLockscreenAutoDim=" + next.disableLockscreenAutoDim
                    + " package=" + context.getPackageName()
                    + " observerRegistered=" + observerRegistered);
            if (changed) {
                Log.i(TAG, "CONFIG_CHANGED source=" + source
                        + " enabled=" + next.enabled
                        + " powerTakeover=" + next.powerTakeover
                        + " hideStatusIcons=" + next.hideStatusIcons);
            }
            if (SYSTEM_UI_PACKAGE.equals(context.getPackageName()) && (notifyUi || changed)) {
                SystemUiDecorationController.onConfigChanged();
            }
            SystemUiKeepAlive.update("config:" + source);
        } catch (Throwable error) {
            cached = new State(false, false, true, false, false);
            Log.e(TAG, "CONFIG_REFRESH_FAILED source=" + source + "; forcing runtime OFF", error);
            if (SYSTEM_UI_PACKAGE.equals(context.getPackageName())) {
                SystemUiDecorationController.onConfigChanged();
            }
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
