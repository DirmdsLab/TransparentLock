package id.asdadasd.transparentlock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class Reflect {
    static Method findMethod(Class<?> type, String name, int parameterCount) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Method method : current.getDeclaredMethods()) {
                if (name.equals(method.getName()) && method.getParameterCount() == parameterCount) {
                    try {
                        method.setAccessible(true);
                    } catch (Throwable ignored) {}
                    return method;
                }
            }
        }
        return null;
    }

    static Method findMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Method method = current.getDeclaredMethod(name, parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    static Field findField(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    static Object getField(Object target, String name) {
        if (target == null) return null;
        try {
            Field field = findField(target.getClass(), name);
            return field == null ? null : field.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    static int getIntField(Object target, String name, int fallback) {
        Object value = getField(target, name);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    static float getFloatField(Object target, String name, float fallback) {
        Object value = getField(target, name);
        return value instanceof Number ? ((Number) value).floatValue() : fallback;
    }

    static Object invoke(Object target, String name, Class<?>[] types, Object... args) throws Exception {
        if (target == null) throw new IllegalStateException("Target is null for " + name);
        Method method = findMethod(target.getClass(), name, types);
        if (method == null) throw new NoSuchMethodException(target.getClass().getName() + "." + name);
        return method.invoke(target, args);
    }

    static boolean invokeBoolean(Object target, String name, boolean fallback, Object... args) {
        if (target == null) return fallback;
        Method method = findMethod(target.getClass(), name, args.length);
        if (method == null) return fallback;
        try {
            Object result = method.invoke(target, args);
            return result instanceof Boolean ? (Boolean) result : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private Reflect() {}
}
