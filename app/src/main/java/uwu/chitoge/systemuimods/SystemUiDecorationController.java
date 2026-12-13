package uwu.chitoge.systemuimods;

import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Hides lockscreen decoration while retaining the Keyguard root, gestures,
 * authentication bouncer, navigation bar and Quick Settings shade.
 */
final class SystemUiDecorationController {
    private static final String TAG = "TransparentLock";

    private static final int STATE_SHADE = 0;
    private static final int STATE_KEYGUARD = 1;
    private static final int STATE_SHADE_LOCKED = 2;

    private static final Set<String> LOCKSCREEN_DECOR_IDS;
    private static final Set<String> STATUS_BAR_INDICATOR_IDS;

    static {
        Set<String> decor = new HashSet<>();
        Collections.addAll(decor,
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
                "nssl_placeholder",
                "clock");
        LOCKSCREEN_DECOR_IDS = Collections.unmodifiableSet(decor);

        Set<String> indicators = new HashSet<>();
        Collections.addAll(indicators,
                "keyguard_status_bar",
                "system_icons_container",
                "system_icons",
                "statusIcons",
                "status_icon_area",
                "status_icon_container",
                "status_bar_icons",
                "status_bar_system_icons",
                "status_bar_contents",
                "status_bar_left_side",
                "status_bar_mobile_signal_group",
                "mobile_combo",
                "mobile_signal_group",
                "mobile_signal",
                "wifi_group",
                "wifi_signal",
                "signal_cluster",
                "battery",
                "battery_icon",
                "battery_meter_view",
                "battery_percentage",
                "battery_percentage_view",
                "status_bar_battery",
                "status_bar_clock",
                "notification_icon_area",
                "notification_lights_out",
                "status_bar_notification_icon_area",
                "privacy_dot",
                "privacy_chip",
                "operator_name",
                "carrier_text",
                "keyguard_carrier_text",
                "vpn",
                "alarm_clock",
                "cast",
                "bluetooth",
                "location",
                "hotspot",
                "volume",
                "zen",
                "rotate",
                "ethernet",
                "headset");
        STATUS_BAR_INDICATOR_IDS = Collections.unmodifiableSet(indicators);
    }

    private static final Map<View, Boolean> KNOWN_VIEWS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Integer> ORIGINAL_VISIBILITY =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<View, Boolean> ORIGINAL_KEEP_SCREEN_ON =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static volatile int statusBarState = -1;
    private static volatile boolean keyguardShowing;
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
        if (previous != state) Log.i(TAG, "STATUS_BAR_STATE " + previous + " -> " + state);
        refreshAll();
    }

    static void onKeyguardShowingChanged(boolean showing) {
        if (keyguardShowing != showing) Log.i(TAG, "KEYGUARD_SHOWING " + showing);
        keyguardShowing = showing;
        refreshAll();
    }

    static boolean shouldBlank() {
        int state = statusBarState;
        boolean lockedUi = state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED || keyguardShowing;
        return RuntimeConfig.enabled() && lockedUi;
    }

    private static boolean shouldKeepKeyguardAwake() {
        return shouldBlank() && (RuntimeConfig.disableLockscreenTimeout()
                || RuntimeConfig.disableLockscreenAutoDim());
    }

    private static boolean isLockscreenDecoration(View view) {
        if (view == null) return false;
        String className = view.getClass().getName();
        if (className.equals("com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout")
                || className.equals("com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer")
                || className.equals("com.android.systemui.statusbar.phone.KeyguardBottomAreaView")
                || className.equals("com.android.systemui.statusbar.policy.Clock")
                || className.endsWith("KeyguardIndicationTextView")
                || className.endsWith("KeyguardIndicationArea")) {
            return true;
        }
        return hasResourceId(view, LOCKSCREEN_DECOR_IDS);
    }

    private static boolean isStatusBarIndicator(View view) {
        if (view == null) return false;
        if (hasResourceId(view, STATUS_BAR_INDICATOR_IDS)) return true;

        String name = view.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        return name.contains("statusbariconview")
                || name.contains("statusbarmobileview")
                || name.contains("statusbarwifiview")
                || name.contains("batterymeterview")
                || name.contains("privacydotview")
                || name.contains("carriertextview")
                || name.contains("operatornameview")
                || name.contains("keyguardstatusbarview");
    }

    private static boolean hasResourceId(View view, Set<String> names) {
        int id = view.getId();
        if (id == View.NO_ID) return false;
        try {
            return names.contains(view.getResources().getResourceEntryName(id));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean shouldHideView(View view) {
        if (!shouldBlank() || view == null) return false;
        if (isLockscreenDecoration(view)) return true;
        return RuntimeConfig.hideStatusIcons() && isStatusBarIndicator(view);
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

    static void onKeyguardRootBound(View root) {
        if (root == null) return;
        synchronized (ORIGINAL_KEEP_SCREEN_ON) {
            if (!ORIGINAL_KEEP_SCREEN_ON.containsKey(root)) {
                ORIGINAL_KEEP_SCREEN_ON.put(root, root.getKeepScreenOn());
            }
        }
        applyKeepScreenOn(root);
        scanViewTree(root);
        Log.i(TAG, "KEYGUARD_ROOT_BOUND class=" + root.getClass().getName()
                + " keepAwake=" + shouldKeepKeyguardAwake());
    }

    static int filterVisibility(View view, int requestedVisibility) {
        if (view == null || internalVisibilityChange.get()) return requestedVisibility;
        KNOWN_VIEWS.put(view, Boolean.TRUE);
        if (shouldHideView(view)) {
            synchronized (ORIGINAL_VISIBILITY) {
                ORIGINAL_VISIBILITY.put(view, requestedVisibility);
            }
            return View.INVISIBLE;
        }
        // Track normal SystemUI updates while the optional hide switch is OFF so
        // restoration always uses the latest requested visibility.
        synchronized (ORIGINAL_VISIBILITY) {
            if (ORIGINAL_VISIBILITY.containsKey(view)) {
                ORIGINAL_VISIBILITY.put(view, requestedVisibility);
            }
        }
        return requestedVisibility;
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
        if (view == null) return;
        KNOWN_VIEWS.put(view, Boolean.TRUE);
        if (!shouldHideView(view)) return;
        boolean firstSeen;
        synchronized (ORIGINAL_VISIBILITY) {
            firstSeen = !ORIGINAL_VISIBILITY.containsKey(view);
            if (firstSeen) ORIGINAL_VISIBILITY.put(view, view.getVisibility());
        }
        if (view.getVisibility() != View.INVISIBLE) {
            if (firstSeen) Log.i(TAG, "DECORATION_HIDDEN " + describe(view));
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

    private static void applyKeepScreenOn(View view) {
        if (view == null) return;
        boolean keepAwake = shouldKeepKeyguardAwake();
        try {
            if (keepAwake) {
                synchronized (ORIGINAL_KEEP_SCREEN_ON) {
                    if (!ORIGINAL_KEEP_SCREEN_ON.containsKey(view)) {
                        ORIGINAL_KEEP_SCREEN_ON.put(view, view.getKeepScreenOn());
                    }
                }
                if (!view.getKeepScreenOn()) view.setKeepScreenOn(true);
            } else {
                Boolean original;
                synchronized (ORIGINAL_KEEP_SCREEN_ON) {
                    original = ORIGINAL_KEEP_SCREEN_ON.get(view);
                }
                if (original != null && view.getKeepScreenOn() != original) {
                    view.setKeepScreenOn(original);
                }
            }
        } catch (Throwable error) {
            Log.w(TAG, "KEEP_SCREEN_ON_UPDATE_FAILED class=" + view.getClass().getName(), error);
        }
    }

    static void onConfigChanged() {
        RuntimeConfig.State state = RuntimeConfig.state();
        Log.i(TAG, "CONFIG_REFRESH enabled=" + state.enabled
                + " hideStatusIcons=" + state.hideStatusIcons
                + " disableTimeout=" + state.disableLockscreenTimeout
                + " disableAutoDim=" + state.disableLockscreenAutoDim);
        refreshAll();
    }

    static void refreshAll() {
        ArrayList<View> knownViews;
        synchronized (KNOWN_VIEWS) {
            knownViews = new ArrayList<>(KNOWN_VIEWS.keySet());
        }

        for (View view : knownViews) {
            if (view == null) continue;
            try {
                Integer original;
                synchronized (ORIGINAL_VISIBILITY) {
                    original = ORIGINAL_VISIBILITY.get(view);
                }

                if (shouldHideView(view)) {
                    if (original == null) {
                        synchronized (ORIGINAL_VISIBILITY) {
                            ORIGINAL_VISIBILITY.put(view, view.getVisibility());
                        }
                    }
                    if (view.getVisibility() != View.INVISIBLE) {
                        setVisibilityInternally(view, View.INVISIBLE);
                    }
                } else if (original != null && view.getVisibility() != original) {
                    restoreVisibility(view, original);
                }
            } catch (Throwable error) {
                Log.w(TAG, "VIEW_REFRESH_FAILED " + describe(view), error);
            }
        }

        ArrayList<View> roots;
        synchronized (ORIGINAL_KEEP_SCREEN_ON) {
            roots = new ArrayList<>(ORIGINAL_KEEP_SCREEN_ON.keySet());
        }
        for (View root : roots) applyKeepScreenOn(root);
    }

    private static void restoreVisibility(View view, int visibility) {
        setVisibilityInternally(view, visibility);
        Log.i(TAG, "DECORATION_RESTORED " + describe(view));
    }

    private SystemUiDecorationController() {}
}
