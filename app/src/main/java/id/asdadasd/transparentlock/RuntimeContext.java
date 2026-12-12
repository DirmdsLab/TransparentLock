package id.asdadasd.transparentlock;

import android.content.Context;

import java.lang.reflect.Method;

final class RuntimeContext {
    private static volatile Context cached;

    static void set(Context context) {
        if (context != null) cached = context;
    }

    static Context get() {
        Context existing = cached;
        if (existing != null) return existing;

        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            Method currentApplication = activityThread.getDeclaredMethod("currentApplication");
            currentApplication.setAccessible(true);
            Object application = currentApplication.invoke(null);
            if (application instanceof Context) {
                cached = (Context) application;
                return cached;
            }

            Method currentActivityThread = activityThread.getDeclaredMethod("currentActivityThread");
            currentActivityThread.setAccessible(true);
            Object thread = currentActivityThread.invoke(null);
            if (thread != null) {
                Method getSystemContext = activityThread.getDeclaredMethod("getSystemContext");
                getSystemContext.setAccessible(true);
                Object context = getSystemContext.invoke(thread);
                if (context instanceof Context) {
                    cached = (Context) context;
                    return cached;
                }
            }
        } catch (Throwable ignored) {
            // The context can be unavailable during early process startup. Retry on next hook.
        }
        return null;
    }

    private RuntimeContext() {}
}
