package uwu.chitoge.systemuimods;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;
import android.util.Log;

/**
 * Makes the master switch a per-boot opt-in. Preferences other than ENABLED
 * persist across boots; ENABLED is cleared once for each new Android boot.
 */
final class BootSessionManager {
    static final String LAST_BOOT_COUNT = "transparent_lock_last_boot_count_v1";
    private static final String TAG = "TransparentLock";
    private static final String BOOT_COUNT = "boot_count";

    static boolean resetMasterSwitchIfNewBoot(Context context, String source) {
        if (context == null) return false;
        try {
            ContentResolver resolver = context.getContentResolver();
            if (!isBootCompleted()) {
                Log.i(TAG, "BOOT_SESSION_WAIT source=" + source + " bootCompleted=false");
                return false;
            }

            int bootCount = readBootCount(resolver);
            if (bootCount < 0) {
                Log.w(TAG, "BOOT_SESSION_NO_BOOT_COUNT source=" + source
                        + "; master switch will remain runtime-default OFF until boot_count is available");
                return false;
            }

            int previousBoot = Settings.Global.getInt(resolver, LAST_BOOT_COUNT, -1);
            if (previousBoot == bootCount) return false;

            boolean writeEnabled = Settings.Global.putInt(resolver, SettingsKeys.ENABLED, 0);
            boolean writeBoot = Settings.Global.putInt(resolver, LAST_BOOT_COUNT, bootCount);
            Log.i(TAG, "BOOT_SESSION_RESET source=" + source
                    + " previousBoot=" + previousBoot
                    + " currentBoot=" + bootCount
                    + " enabledWrite=" + writeEnabled
                    + " bootMarkerWrite=" + writeBoot
                    + " masterEnabled=false");
            return true;
        } catch (Throwable error) {
            Log.e(TAG, "BOOT_SESSION_RESET_FAILED source=" + source, error);
            return false;
        }
    }


    static boolean isCurrentBootMarked(Context context) {
        if (context == null || !isBootCompleted()) return false;
        try {
            ContentResolver resolver = context.getContentResolver();
            int bootCount = readBootCount(resolver);
            int previousBoot = Settings.Global.getInt(resolver, LAST_BOOT_COUNT, -1);
            boolean ready = bootCount >= 0 && bootCount == previousBoot;
            Log.i(TAG, "BOOT_SESSION_STATUS bootCount=" + bootCount
                    + " markedBoot=" + previousBoot + " ready=" + ready);
            return ready;
        } catch (Throwable error) {
            Log.w(TAG, "BOOT_SESSION_STATUS_FAILED", error);
            return false;
        }
    }


    private static int readBootCount(ContentResolver resolver) {
        int value = Settings.Global.getInt(resolver, BOOT_COUNT, -1);
        if (value >= 0) return value;
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            java.lang.reflect.Method get = properties.getDeclaredMethod(
                    "get", String.class, String.class);
            get.setAccessible(true);
            Object property = get.invoke(null, "sys.boot_count", "-1");
            return Integer.parseInt(String.valueOf(property));
        } catch (Throwable ignored) {
            return -1;
        }
    }

    static boolean isBootCompleted() {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            java.lang.reflect.Method get = properties.getDeclaredMethod(
                    "get", String.class, String.class);
            get.setAccessible(true);
            Object value = get.invoke(null, "sys.boot_completed", "0");
            return "1".equals(String.valueOf(value));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private BootSessionManager() {}
}
