package id.asdadasd.transparentlock;

import android.os.Build;

import java.lang.reflect.Method;
import java.util.Locale;

final class DeviceGuard {
    private static final int REQUIRED_SDK = 36;

    static boolean isSupported() {
        if (Build.VERSION.SDK_INT < REQUIRED_SDK) return false;

        StringBuilder identity = new StringBuilder();
        append(identity, Build.MODEL);
        append(identity, Build.DEVICE);
        append(identity, Build.PRODUCT);
        append(identity, Build.FINGERPRINT);
        append(identity, Build.DISPLAY);
        append(identity, Build.MANUFACTURER);

        String[] properties = new String[] {
                "ro.product.device",
                "ro.product.vendor.device",
                "ro.product.model",
                "ro.product.vendor.model",
                "ro.build.fingerprint",
                "ro.vendor.build.fingerprint",
                "ro.build.display.id",
                "ro.lineage.version"
        };
        for (String key : properties) append(identity, systemProperty(key));

        String allIdentity = identity.toString().toLowerCase(Locale.ROOT);
        String gsiIdentity = ((Build.DISPLAY == null ? "" : Build.DISPLAY) + " "
                + systemProperty("ro.build.display.id") + " "
                + systemProperty("ro.lineage.version")).toLowerCase(Locale.ROOT);
        return allIdentity.contains("x1101b") && gsiIdentity.contains("23.2");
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

    private static void append(StringBuilder builder, String value) {
        if (value != null && !value.isEmpty()) builder.append(' ').append(value);
    }

    private DeviceGuard() {}
}
