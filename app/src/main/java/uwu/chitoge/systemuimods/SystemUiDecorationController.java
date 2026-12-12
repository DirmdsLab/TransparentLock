package uwu.chitoge.systemuimods;

import android.view.View;
import android.view.ViewGroup;
import android.util.Log;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Keeps the lockscreen's decorative content out of the way while preserving the
 * Keyguard root, touch/gesture handling, bouncer, navigation bar and QS surfaces.
 *
 * This class deliberately hides only known lockscreen decorations. It never hides
 * KeyguardRootView or the credential/bouncer views.
 */
final class SystemUiDecorationController {
    private static final String TAG = "TransparentLock";

    private static final int STATE_SHADE = 0;
    private static final int STATE_KEYGUARD = 1;
    private static final int STATE_SHADE_LOCKED = 2;

    private static final Set<String> TARGET_IDS;
    static {
        Set<String> ids = new HashSet<>();
        Collections.addAll(ids,
                "keyguard_status_view",
                "lockscreen_clock_view",
                "lockscreen_clock_view_large",
                "smartspace_container",
                "tag_smartspace_view",
                "bc_smartspace_view",
                "date_smartspace_view",
                "date_smartspace_view_large",
                "weather_smartspace_view",
                "weather_smartspace_view_large",
                "analog_clock",
                "low_light_text_clock",
                "status_view_media_container",
                "aod_notification_icon_container",
                "notification_stack_scroller",
                "shared_notification_container",
                "keyguard_status_bar",
                "keyguard_indication_area",
                "keyguard_indication_text",
                "keyguard_indication_text_bottom",
                "keyguard_bottom_area",
                "start_button",
                "end_button",
                "device_entry_icon_view",
                "device_entry_icon_bg",
                "device_entry_icon_fg",
                "lock_icon_view",
                "lock_icon_bg",
                "system_icons_container",
                "statusIcons",
                "status_icon_area",
                "keyguard_carrier_text",
                "carrier_text",
                "nssl_placeholder",
                "clock");
        TARGET_IDS = Collections.unmodifiableSet(ids);
    }

    private static final Map<View, Integer> ORIGINAL_VISIBILITY =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile int statusBarState = -1;
    private static volatile boolean keyguardShowing;
    private static volatile boolean restoring;
    private static final ThreadLocal<Boolean> internalVisibilityChange =
            ThreadLocal.withInitial(() -> false);

    static void onStatusBarStateChanged(int state) {
        int previous = statusBarState;
        statusBarState = state;
        if (state == STATE_SHADE) {
            keyguardShowing = false;
        } else if (state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED) {
            keyguardShowing = true;
        }
        if (previous != state) Log.i(TAG, "StatusBar state=" + state);
        refreshAll();
    }

    static void onKeyguardShowingChanged(boolean showing) {
        if (keyguardShowing != showing) Log.i(TAG, "Keyguard showing=" + showing);
        keyguardShowing = showing;
        refreshAll();
    }

    static boolean shouldBlank() {
        int state = statusBarState;
        boolean lockedUi = state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED || keyguardShowing;
        return RuntimeConfig.enabled() && lockedUi;
    }

    static boolean isTargetView(View view) {
        if (view == null) return false;

        String className = view.getClass().getName();
        if (className.equals("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
                || className.equals("com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer")
                || className.equals("com.android.systemui.statusbar.phone.KeyguardStatusBarView")
                || className.equals("com.android.systemui.statusbar.phone.KeyguardBottomAreaView")
                || className.equals("com.android.systemui.statusbar.policy.Clock")
                || className.endsWith("KeyguardIndicationTextView")
                || className.endsWith("KeyguardIndicationArea")) {
            return true;
        }

        int id = view.getId();
        if (id == View.NO_ID) return false;
        try {
            String entryName = view.getResources().getResourceEntryName(id);
            return TARGET_IDS.contains(entryName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean isBackgroundScrim(View view) {
        if (view == null) return false;
        Object scrimName = Reflect.getField(view, "mScrimName");
        if (scrimName != null) {
            String name = String.valueOf(scrimName);
            if ("behind_scrim".equals(name) || "notifications_scrim".equals(name)) return true;
            if ("front_scrim".equals(name)) return false;
        }
        int id = view.getId();
        if (id != View.NO_ID) {
            try {
                String entryName = view.getResources().getResourceEntryName(id);
                return "scrim_behind".equals(entryName)
                        || "scrim_notifications".equals(entryName)
                        || "scrim_behind_view".equals(entryName)
                        || "scrim_notifications_view".equals(entryName);
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** Called after a View is attached/added to a hierarchy. */
    static void onViewAdded(View view) {
        if (view != null) onViewAddedShallow(view);
    }

    static int filterVisibility(View view, int requestedVisibility) {
        if (restoring || internalVisibilityChange.get()
                || !isTargetView(view) || !shouldBlank()) return requestedVisibility;

        synchronized (ORIGINAL_VISIBILITY) {
            if (!ORIGINAL_VISIBILITY.containsKey(view)) {
                ORIGINAL_VISIBILITY.put(view, view.getVisibility());
            }
            // Remember every normal SystemUI visibility update, including INVISIBLE/GONE.
            ORIGINAL_VISIBILITY.put(view, requestedVisibility);
        }
        return View.INVISIBLE;
    }

    static void scanViewTree(View view) {
        if (view == null) return;
        onViewAddedShallow(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int count;
            try { count = group.getChildCount(); } catch (Throwable ignored) { return; }
            for (int i = 0; i < count; i++) {
                View child;
                try { child = group.getChildAt(i); } catch (Throwable ignored) { continue; }
                if (child != null) scanViewTree(child);
            }
        }
    }

    private static void onViewAddedShallow(View view) {
        if (!isTargetView(view)) return;
        boolean firstSeen;
        synchronized (ORIGINAL_VISIBILITY) {
            firstSeen = !ORIGINAL_VISIBILITY.containsKey(view);
            if (firstSeen) ORIGINAL_VISIBILITY.put(view, view.getVisibility());
        }
        if (shouldBlank() && view.getVisibility() != View.INVISIBLE) {
            if (firstSeen) Log.i(TAG, "Hiding lockscreen decoration " + describe(view));
            setVisibilityInternally(view, View.INVISIBLE);
        }
    }

    private static void setVisibilityInternally(View view, int visibility) {
        boolean previous = internalVisibilityChange.get();
        internalVisibilityChange.set(true);
        try { view.setVisibility(visibility); }
        finally { internalVisibilityChange.set(previous); }
    }

    private static String describe(View view) {
        String name = view.getClass().getName();
        int id = view.getId();
        if (id != View.NO_ID) {
            try { name += "#" + view.getResources().getResourceEntryName(id); }
            catch (Throwable ignored) { name += "#id=" + id; }
        }
        return name;
    }

    static void onConfigChanged() {
        Log.i(TAG, "Config observer requested lockscreen decoration refresh");
        refreshAll();
    }

    static void refreshAll() {
        if (shouldBlank()) {
            ArrayList<View> views;
            synchronized (ORIGINAL_VISIBILITY) {
                views = new ArrayList<>(ORIGINAL_VISIBILITY.keySet());
            }
            for (View view : views) {
                if (view == null) continue;
                try {
                    if (isTargetView(view) && view.getVisibility() != View.INVISIBLE) {
                        setVisibilityInternally(view, View.INVISIBLE);
                    }
                } catch (Throwable ignored) {}
            }
            return;
        }

        ArrayList<Map.Entry<View, Integer>> entries = new ArrayList<>();
        synchronized (ORIGINAL_VISIBILITY) {
            for (Map.Entry<View, Integer> entry : ORIGINAL_VISIBILITY.entrySet()) {
                entries.add(new AbstractMap.SimpleImmutableEntry<>(entry.getKey(), entry.getValue()));
            }
            ORIGINAL_VISIBILITY.clear();
        }
        restoring = true;
        try {
            for (Map.Entry<View, Integer> entry : entries) {
                View view = entry.getKey();
                if (view == null) continue;
                try { view.setVisibility(entry.getValue()); } catch (Throwable ignored) {}
            }
        } finally {
            restoring = false;
        }
    }

    private SystemUiDecorationController() {}
}
