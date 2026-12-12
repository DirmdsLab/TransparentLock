package uwu.chitoge.systemuimods;

import android.view.View;
import android.view.ViewGroup;
import android.util.Log;

import java.lang.reflect.Array;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Hides lockscreen-only decoration while preserving the Keyguard root, bouncer, QS and nav. */
final class SystemUiDecorationController {
    private static final String TAG = "TransparentLock";

    private static final int STATE_SHADE = 0;
    private static final int STATE_KEYGUARD = 1;
    private static final int STATE_SHADE_LOCKED = 2;

    private static final Set<String> TARGET_IDS;
    static {
        Set<String> ids = new HashSet<>();
        Collections.addAll(ids,
                // Keyguard clock / smartspace.
                "keyguard_status_view",
                "lockscreen_clock_view",
                "lockscreen_clock_view_large",
                "keyguard_clock_view",
                "keyguard_clock_view_large",
                "clock_view",
                "clock_container",
                "clockView",
                "big_clock_container",
                "small_clock_container",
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
                // Notification cards and lockscreen notification icons.
                "notification_stack_scroller",
                "notification_stack_scroll_layout",
                "shared_notification_container",
                "notification_main_column_container",
                "notification_main_column",
                "notification_icon_area",
                "notification_icon_container",
                "aod_notification_icon_container",
                "nssl_placeholder",
                // Lock-screen-only status and indication elements.
                "keyguard_status_bar",
                "keyguard_indication_area",
                "keyguard_indication_text",
                "keyguard_indication_text_bottom",
                "keyguard_indication_charging_time",
                "keyguard_indication_charging_time_dock",
                "keyguard_indication_charging_time_fast",
                "keyguard_indication_charging_time_slowly",
                "keyguard_indication_charging_time_wireless",
                "keyguard_bottom_area",
                "keyguard_carrier_text",
                "carrier_text",
                "system_icons_container",
                "statusIcons",
                "status_icon_area",
                "start_button",
                "end_button",
                "device_entry_icon_view",
                "device_entry_icon_bg",
                "device_entry_icon_fg",
                "lock_icon_view",
                "lock_icon_bg",
                "clock");
        TARGET_IDS = Collections.unmodifiableSet(ids);
    }

    private static final Map<View, Integer> ORIGINAL_VISIBILITY =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Boolean> ROOT_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile int statusBarState = -1;
    private static volatile boolean keyguardShowing;
    private static volatile boolean restoring;
    private static final ThreadLocal<Boolean> internalVisibilityChange =
            ThreadLocal.withInitial(() -> false);

    static void onStatusBarStateChanged(int state) {
        int previous = statusBarState;
        statusBarState = state;
        if (state == STATE_SHADE) keyguardShowing = false;
        else if (state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED) keyguardShowing = true;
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

        // Android 16 clock plugins use FlexClock views rather than the legacy Clock widget.
        if (className.endsWith("FlexClockViewGroup")
                || className.endsWith("FlexClockTextView")
                || className.equals("com.android.keyguard.KeyguardClockSwitch")
                || className.equals("com.android.systemui.keyguard.ui.view.KeyguardClockView")) {
            return true;
        }

        if (className.equals("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
                || className.equals("com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer")
                || className.equals("com.android.systemui.statusbar.phone.KeyguardStatusBarView")
                || className.equals("com.android.systemui.statusbar.phone.KeyguardBottomAreaView")
                || className.equals("com.android.systemui.statusbar.policy.Clock")
                || className.equals("com.android.systemui.keyguard.ui.view.KeyguardIndicationArea")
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
            // Remember SystemUI's latest requested state so it can be restored exactly.
            ORIGINAL_VISIBILITY.put(view, requestedVisibility);
        }
        return View.INVISIBLE;
    }

    static void scanViewTree(View view) {
        if (view == null) return;
        ROOT_VIEWS.put(view, Boolean.TRUE);
        scanViewTreeInternal(view);
    }

    private static void scanViewTreeInternal(View view) {
        if (view == null) return;
        onViewAddedShallow(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int count;
            try { count = group.getChildCount(); } catch (Throwable ignored) { return; }
            for (int i = 0; i < count; i++) {
                View child;
                try { child = group.getChildAt(i); } catch (Throwable ignored) { continue; }
                if (child != null) scanViewTreeInternal(child);
            }
        }
    }

    /** Hide actual small/large clock plugin views, even when they have no useful resource ID. */
    static void hideClockControllerViews(Object clockController) {
        if (clockController == null || !shouldBlank()) return;
        try {
            hideClockFace(Reflect.getProperty(clockController, "smallClock"));
            hideClockFace(Reflect.getProperty(clockController, "largeClock"));
        } catch (Throwable error) {
            Log.w(TAG, "Could not inspect dynamic clock controller", error);
        }
    }

    private static void hideClockFace(Object clockFace) {
        if (clockFace == null) return;
        Object layout = Reflect.getProperty(clockFace, "layout");
        Object views = Reflect.getProperty(layout, "views");
        if (views instanceof Iterable<?>) {
            for (Object item : (Iterable<?>) views) {
                if (item instanceof View) forceHide((View) item);
            }
        } else if (views != null && views.getClass().isArray()) {
            int length = Array.getLength(views);
            for (int i = 0; i < length; i++) {
                Object item = Array.get(views, i);
                if (item instanceof View) forceHide((View) item);
            }
        }
    }

    /** Force-hide a specific known lockscreen-only view without depending on its resource name. */
    static void forceHide(View view) {
        if (view == null || !shouldBlank()) return;
        synchronized (ORIGINAL_VISIBILITY) {
            if (!ORIGINAL_VISIBILITY.containsKey(view)) {
                ORIGINAL_VISIBILITY.put(view, view.getVisibility());
            }
        }
        setVisibilityInternally(view, View.INVISIBLE);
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
            ArrayList<View> roots;
            synchronized (ROOT_VIEWS) { roots = new ArrayList<>(ROOT_VIEWS.keySet()); }
            for (View root : roots) {
                if (root != null) {
                    try { scanViewTreeInternal(root); } catch (Throwable ignored) {}
                }
            }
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
