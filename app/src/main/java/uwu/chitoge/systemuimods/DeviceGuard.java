package uwu.chitoge.systemuimods;

import android.os.Build;

import java.lang.reflect.Method;
import java.util.Locale;

/** Device allow-list. The ROM display string is diagnostic, not a hard gate. */
final class DeviceGuard {
    private static final int MINIMUM_SDK = 35;

    static boolean isSupported() {
        String identity = (Build.MODEL + " " + Build.DEVICE + " " + Build.PRODUCT + " "
                + Build.FINGERPRINT + " " + Build.MANUFACTURER).toLowerCase(Locale.ROOT);
        return Build.VERSION.SDK_INT >= MINIMUM_SDK && identity.contains("x1101b");
    }

    static String diagnosticSummary() {
        return "sdk=" + Build.VERSION.SDK_INT
                + " model=" + safe(Build.MODEL)
                + " device=" + safe(Build.DEVICE)
                + " product=" + safe(Build.PRODUCT)
                + " fingerprint=" + safe(Build.FINGERPRINT)
                + " display=" + safe(Build.DISPLAY)
                + " buildDisplayId=" + systemProperty("ro.build.display.id")
                + " lineageVersion=" + systemProperty("ro.lineage.version");
    }

    private static String systemProperty(String key) {
        try {
            Class<?> type = Class.forName("android.os.SystemProperties");
            Method get = type.getDeclaredMethod("get", String.class, String.class);
            get.setAccessible(true);
            Object value = get.invoke(null, key, "");
            return value == null ? "" : String.valueOf(value);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private DeviceGuard() {}
}
