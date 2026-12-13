package uwu.chitoge.systemuimods;

import android.app.KeyguardManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.TextView;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

/**
 * Hides Keyguard decorations and top status-bar visuals while preserving the
 * PhoneStatusBarView touch root for Quick Settings swipe-down. Navigation UI is
 * deliberately untouched; the bottom launcher/home indicator is not modified.
 */
final class SystemUiDecorationController {
    private static final String TAG = "TransparentLock";

    private static final int STATE_SHADE = 0;
    private static final int STATE_KEYGUARD = 1;
    private static final int STATE_SHADE_LOCKED = 2;

    private static final Set<String> LOCKSCREEN_DECOR_IDS;
    private static final Set<String> STATUS_BAR_INDICATOR_IDS;
    private static final String[] LOCKSCREEN_ID_TOKENS = {
            "keyguard_clock", "lockscreen_clock", "clock_view", "clock_container",
            "clock_switch", "clock_frame", "clock_text", "clock", "date_view", "date_text", "date",
            "smartspace", "keyguard_indication", "indication_area", "indication_text",
            "owner_info", "ownerinfo", "charging_time", "charging_status",
            "charging_estimate", "battery_estimate", "user_chip", "user_avatar", "user_switcher", "keyguard_bottom_area",
            "device_entry_icon", "lock_icon", "aod_notification_icon",
            "notification_stack", "shared_notification_container"
    };
    private static final String[] STATUS_BAR_ID_TOKENS = {
            "status_bar_contents", "status_bar_icons", "status_icon_area",
            "status_icon_container", "system_icons", "notification_icon_area",
            "mobile_signal", "mobile_group", "wifi_group", "battery", "carrier",
            "operator_name", "status_bar_clock", "status_bar_user_chip_container", "privacy_dot", "privacy_chip",
            "vpn", "alarm_clock", "bluetooth", "location", "hotspot", "ethernet"
    };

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
                "clock",
                "owner_info",
                "owner_info_text",
                "charging_status",
                "charging_estimate",
                "battery_estimate");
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
    private static final Map<View, Drawable> ORIGINAL_STATUS_BAR_BACKGROUNDS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Set<View> SCAN_ROOTS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> STATUS_BAR_ROOTS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> TARGET_ROOTS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<View> HIDDEN_VIEWS_LOGGED =
            Collections.newSetFromMap(new WeakHashMap<>());

    private static volatile int statusBarState = -1;
    private static volatile boolean keyguardShowing;
    private static volatile boolean keyguardManagerLocked;
    private static final Pattern ENGLISH_DATE_PATTERN = Pattern.compile(
            "(?i)^(?:mon|tue|wed|thu|fri|sat|sun)(?:day)?[,]?\\s+"
                    + "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\\s+"
                    + "\\d{1,2}(?:,?\\s+\\d{4})?$"
    );
    private static final Set<View> DRAW_SUPPRESSION_LOGGED =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> internalVisibilityChange =
            ThreadLocal.withInitial(() -> false);

    static void onStatusBarStateChanged(int state) {
        refreshKeyguardManagerState("status_bar_state");
        int previous = statusBarState;
        statusBarState = state;
        // Do not infer that Keyguard is gone merely because the shade state changes.
        // On several SystemUI flows SHADE can be entered while Keyguard is still secure.
        if (previous != state) Log.i(TAG, "STATUS_BAR_STATE " + previous + " -> " + state);
        logDecorationGate("status_bar_state");
        refreshAll();
        SystemUiKeepAlive.update("status_bar_state=" + state);
    }

    static void onKeyguardShowingChanged(boolean showing) {
        keyguardShowing = showing;
        refreshKeyguardManagerState("keyguard_showing");
        Log.i(TAG, "KEYGUARD_SHOWING authoritative=" + showing);
        logDecorationGate("keyguard_showing");
        refreshAll();
        SystemUiKeepAlive.update("keyguard_showing=" + showing);
    }

    static boolean shouldBlank() {
        int state = statusBarState;
        boolean lockedUi = state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED
                || keyguardShowing || keyguardManagerLocked;
        boolean enabled = RuntimeConfig.enabled();
        return enabled && lockedUi;
    }

    private static void logDecorationGate(String reason) {
        RuntimeConfig.State config = RuntimeConfig.state();
        int state = statusBarState;
        boolean lockedUi = state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED
                || keyguardShowing || keyguardManagerLocked;
        Log.i(TAG, "DECORATION_GATE reason=" + reason
                + " enabled=" + config.enabled
                + " hideStatusBarContent=" + config.hideStatusIcons
                + " statusBarState=" + state
                + " keyguardShowing=" + keyguardShowing
                + " keyguardManagerLocked=" + keyguardManagerLocked
                + " lockedUi=" + lockedUi
                + " shouldBlank=" + (config.enabled && lockedUi));
    }

    static boolean isKeyguardUiShowing() {
        int state = statusBarState;
        return keyguardShowing || keyguardManagerLocked
                || state == STATE_KEYGUARD || state == STATE_SHADE_LOCKED;
    }

    private static boolean shouldHideStatusBarContent() {
        return shouldBlank() && RuntimeConfig.hideStatusIcons();
    }

    private static boolean shouldKeepKeyguardAwake() {
        return shouldBlank() && (RuntimeConfig.disableLockscreenTimeout()
                || RuntimeConfig.disableLockscreenAutoDim());
    }

    private static boolean isDateDecoration(View view) {
        if (view == null) return false;
        String className = view.getClass().getName().toLowerCase(Locale.ROOT);
        String simpleName = view.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        String id = resourceEntryName(view);
        if (className.contains("variabledateview") || className.contains("dateview")
                || simpleName.equals("dateview") || simpleName.equals("variabledateview")) {
            return true;
        }
        if (id != null && (id.equals("date_view") || id.equals("date_text")
                || id.equals("keyguard_date") || id.equals("keyguard_date_view")
                || id.equals("keyguard_date_text") || id.equals("clock_date")
                || id.equals("date"))) {
            return true;
        }
        return hasKeyguardAncestor(view) && isDateText(view);
    }

    private static boolean hasKeyguardAncestor(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < 32; depth++) {
            String name = current.getClass().getName().toLowerCase(Locale.ROOT);
            if (name.contains("keyguard") || name.contains("flexclock")
                    || name.contains("variabledateview") || name.contains("quickstatusbarheader")) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static boolean isDateText(View view) {
        if (!(view instanceof TextView)) return false;
        try {
            CharSequence value = ((TextView) view).getText();
            if (value == null) return false;
            String text = value.toString().trim();
            return text.length() <= 48 && ENGLISH_DATE_PATTERN.matcher(text).matches();
        } catch (Throwable ignored) {
            return false;
        }
    }

    static boolean shouldSuppressDateDrawing(View view) {
        return shouldBlank() && view != null && isDateDecoration(view);
    }

    static boolean shouldSuppressClockDrawing(View view) {
        return shouldBlank() && view != null
                && view.getClass().getName().toLowerCase(Locale.ROOT).contains("flexclockviewgroup");
    }

    static boolean shouldSuppressDecorativeGroupChildren(ViewGroup group) {
        if (group == null) return false;
        if (isPhoneStatusBarRoot(group) || isKeyguardStatusBarRoot(group)) {
            return shouldHideStatusBarContent();
        }
        return shouldSuppressClockDrawing(group);
    }

    static boolean shouldHideDateTextView(View view) {
        return shouldBlank() && view != null && isDateDecoration(view);
    }

    static void onDateTextUpdated(View view, String source) {
        if (!shouldHideDateTextView(view)) return;
        Log.i(TAG, "DATE_TEXT_UPDATE_MATCH source=" + source + " " + describe(view));
        onViewAdded(view);
    }

    static void logDrawSuppressed(View view, String method) {
        if (view == null) return;
        synchronized (DRAW_SUPPRESSION_LOGGED) {
            if (DRAW_SUPPRESSION_LOGGED.contains(view)) return;
            DRAW_SUPPRESSION_LOGGED.add(view);
        }
        Log.i(TAG, "VISUAL_DRAW_SUPPRESSED method=" + method + " " + describe(view));
    }

    private static void refreshKeyguardManagerState(String reason) {
        try {
            android.content.Context context = RuntimeContext.get();
            if (context == null) return;
            Object service = context.getSystemService(android.content.Context.KEYGUARD_SERVICE);
            if (!(service instanceof KeyguardManager)) return;
            boolean locked = ((KeyguardManager) service).isKeyguardLocked();
            boolean changed = keyguardManagerLocked != locked;
            keyguardManagerLocked = locked;
            if (changed) {
                Log.i(TAG, "KEYGUARD_MANAGER_STATE reason=" + reason + " locked=" + locked);
            }
        } catch (Throwable error) {
            Log.w(TAG, "KEYGUARD_MANAGER_STATE_READ_FAILED reason=" + reason, error);
        }
    }

    private static boolean isLockscreenDecoration(View view) {
        if (view == null) return false;
        if (isDateDecoration(view)) return true;
        if (hasResourceId(view, LOCKSCREEN_DECOR_IDS) || hasResourceIdToken(view, LOCKSCREEN_ID_TOKENS)) {
            return true;
        }

        String name = view.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("keyguardclock")
                || name.contains("clockview")
                || name.contains("textclock")
                || name.contains("digitalclock")
                || name.contains("dateview")
                || name.contains("smartspace")
                || name.contains("keyguardindication")
                || name.contains("indicationtext")
                || name.contains("ownerinfo")
                || name.contains("chargingstatus")
                || name.contains("chargingestimate")
                || name.contains("wirelesscharginglayout")
                || name.contains("wirelesschargingview")
                || name.contains("charginganimation")
                || name.contains("batteryestimate")
                || name.contains("keyguardbottomarea")
                || name.contains("keyguardindicationarea")
                || name.contains("keyguardindicationtextview")
                || name.contains("notificationstackscrolllayout")
                || name.contains("flexclockviewgroup")
                || name.contains("flexclocktextview")
                || name.contains("digitalclocktextview")
                || name.contains("variabledateview")
                || name.contains("wirelesschargingview")
                || name.contains("charginganimation")
                || name.contains("deviceentryicon")
                || name.contains("lockicon");
    }

    private static boolean isStatusBarIndicator(View view) {
        if (view == null) return false;
        if (hasResourceId(view, STATUS_BAR_INDICATOR_IDS) || hasResourceIdToken(view, STATUS_BAR_ID_TOKENS)) {
            return true;
        }

        String name = view.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("statusbariconview")
                || name.contains("statusbarmobileview")
                || name.contains("statusbarwifiview")
                || name.contains("batterymeterview")
                || name.contains("privacydotview")
                || name.contains("carriertext")
                || name.contains("operatornameview")
                || name.contains("keyguardstatusbarview")
                || name.contains("notificationiconarea")
                || name.contains("userchip")
                || name.contains("useravatar")
                || name.contains("statusbarbatteryview")
                || name.contains("statusbariconcontainer")
                || name.contains("statusbarcarrier");
    }

    private static boolean hasResourceId(View view, Set<String> names) {
        String entry = resourceEntryName(view);
        return entry != null && names.contains(entry);
    }

    private static boolean hasResourceIdToken(View view, String[] tokens) {
        String entry = resourceEntryName(view);
        if (entry == null) return false;
        for (String token : tokens) {
            if (entry.contains(token)) return true;
        }
        return false;
    }

    private static String resourceEntryName(View view) {
        if (view == null || view.getId() == View.NO_ID) return null;
        try {
            return view.getResources().getResourceEntryName(view.getId()).toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isPhoneStatusBarRoot(View view) {
        if (view == null) return false;
        String simple = view.getClass().getSimpleName();
        return "PhoneStatusBarView".equals(simple);
    }

    private static boolean isStatusBarWindowRoot(View view) {
        if (view == null) return false;
        return "StatusBarWindowView".equals(view.getClass().getSimpleName());
    }

    private static boolean isScanRoot(View view) {
        return isPhoneStatusBarRoot(view) || isStatusBarWindowRoot(view)
                || isKeyguardStatusBarRoot(view)
                || isNotificationStack(view)
                || view != null && (view.getClass().getName().toLowerCase(Locale.ROOT).contains("flexclockviewgroup")
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("keyguardindicationarea")
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("headsupstatusbarview"));
    }

    private static boolean isNavigationBarRoot(View view) {
        if (view == null) return false;
        String simple = view.getClass().getSimpleName();
        return "NavigationBarView".equals(simple)
                || "NavigationBarFrame".equals(simple)
                || "NavigationBarInflaterView".equals(simple);
    }

    private static boolean isKeyguardStatusBarRoot(View view) {
        if (view == null) return false;
        String simple = view.getClass().getSimpleName();
        String id = resourceEntryName(view);
        return "KeyguardStatusBarView".equals(simple)
                || (id != null && "keyguard_header".equals(id));
    }

    private static boolean isStatusBarContentsContainer(View view) {
        if (view == null) return false;
        String id = resourceEntryName(view);
        return id != null && "status_bar_contents".equals(id);
    }

    private static boolean isNotificationStack(View view) {
        if (view == null) return false;
        String simple = view.getClass().getSimpleName();
        String id = resourceEntryName(view);
        return "NotificationStackScrollLayout".equals(simple)
                || (id != null && ("notification_stack_scroller".equals(id)
                || "shared_notification_container".equals(id)));
    }

    private static boolean isExplicitlyHiddenClass(View view) {
        if (view == null) return false;
        String name = view.getClass().getName().toLowerCase(Locale.ROOT);
        return name.contains("flexclockviewgroup")
                || name.contains("flexclocktextview")
                || name.contains("digitalclocktextview")
                || name.contains("keyguardindicationarea")
                || name.contains("keyguardindicationtextview")
                || name.contains("headsupstatusbarview")
                || name.contains("variabledateview")
                || name.contains("dateview")
                || name.contains("expandablenotificationrow")
                || name.contains("notificationstackscrolllayout")
                || name.contains("wirelesschargingview");
    }

    private static View findPhoneStatusBarRoot(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < 32; depth++) {
            if (isPhoneStatusBarRoot(current)) return current;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return null;
    }

    private static boolean isStatusBarContentDescendant(View view) {
        View root = findPhoneStatusBarRoot(view);
        return root != null && root != view;
    }

    private static boolean isQuickSettingsDescendant(View view) {
        View current = view;
        for (int depth = 0; current != null && depth < 32; depth++) {
            String name = current.getClass().getSimpleName().toLowerCase(Locale.ROOT);
            if (name.contains("quickstatusbarheader")
                    || name.contains("quicksettings")
                    || name.startsWith("qspanel")
                    || name.contains("qscontainer")
                    || name.contains("qsfragment")
                    || name.contains("tilelayout")) {
                return true;
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static boolean shouldHideView(View view) {
        if (!shouldBlank() || view == null) return false;

        // Date is a lockscreen decoration even if this ROM places VariableDateView
        // inside a shared QuickStatusBarHeader hierarchy. Hide only the date view;
        // the Quick Settings panel and its gesture path remain intact.
        if (isDateDecoration(view)) return true;

        // Quick Settings has its own panel and gesture path. Never hide its other descendants.
        if (isQuickSettingsDescendant(view)) return false;

        // Preserve the three gesture/touch roots. We hide only their visual children.
        if (isPhoneStatusBarRoot(view)
                || isStatusBarWindowRoot(view)
                || isNavigationBarRoot(view)) return false;

        // Notifications are a separate Keyguard content region, not Quick Settings.
        if (isNotificationStack(view)) return true;

        // Concrete lockscreen decorations confirmed by the uploaded SystemUI.apk.
        if (isExplicitlyHiddenClass(view)) return true;
        if (isLockscreenDecoration(view)) return true;

        if (shouldHideStatusBarContent()) {
            // Hide the whole visual status-bar strip and the Keyguard header.
            // PhoneStatusBarView remains visible to keep swipe-down hit testing.
            if (isStatusBarContentsContainer(view) || isKeyguardStatusBarRoot(view)) return true;
            if (isStatusBarContentDescendant(view)) return true;
            if (isStatusBarIndicator(view)) return true;
        }
        return false;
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
        if (view == null) return;
        try {
            RuntimeContext.set(view.getContext());
            RuntimeConfig.initialize(view.getContext());
            SystemUiKeepAlive.initialize(view.getContext());
        } catch (Throwable ignored) {}
        if (isScanRoot(view) || isKeyguardStatusBarRoot(view)) {
            refreshKeyguardManagerState("view_added:" + view.getClass().getSimpleName());
        }
        onViewAddedShallow(view);
        if (isScanRoot(view)) {
            synchronized (SCAN_ROOTS) { SCAN_ROOTS.add(view); }
        }

        View phoneStatusBar = findPhoneStatusBarRoot(view);
        if (phoneStatusBar != null) {
            scanViewTree(phoneStatusBar);
        } else if (isScanRoot(view)) {
            scanViewTree(view);
        }

        View current = view;
        for (int depth = 0; current != null && depth < 32; depth++) {
            if (isStatusBarWindowRoot(current)) {
                applyStatusBarRootBackground(current);
                rememberAndApplyKeepScreenOn(current);
            }
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
    }

    static void onExplicitViewLifecycle(View view, String hookClass, String hookMethod) {
        if (view == null) return;
        onViewAdded(view);
        boolean statusRoot = isPhoneStatusBarRoot(view)
                || isStatusBarWindowRoot(view);
        if (isScanRoot(view)) {
            synchronized (SCAN_ROOTS) { SCAN_ROOTS.add(view); }
        }
        if (isDateDecoration(view)) {
            Log.i(TAG, "DATE_VIEW_CANDIDATE source=" + hookClass + "." + hookMethod
                    + " class=" + view.getClass().getName()
                    + " id=" + resourceEntryName(view));
        }
        boolean diagnosticRoot = statusRoot
                || isKeyguardStatusBarRoot(view)
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("flexclockviewgroup")
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("keyguardindicationarea")
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("headsupstatusbarview")
                || view.getClass().getName().toLowerCase(Locale.ROOT).contains("variabledateview")
                || isNotificationStack(view);
        if (diagnosticRoot) {
            logTargetTreeOnce(view, hookClass + "." + hookMethod);
        } else if (isExplicitlyHiddenClass(view)
                || (shouldHideStatusBarContent() && isStatusBarIndicator(view))) {
            logTargetOnce(view, hookClass + "." + hookMethod);
        }
        if (isScanRoot(view)) scanViewTree(view);
    }

    static int filterSubclassVisibility(View view, int requestedVisibility) {
        return filterVisibility(view, requestedVisibility);
    }

    static boolean beginVisibilityPassThrough() {
        boolean previous = internalVisibilityChange.get();
        internalVisibilityChange.set(true);
        return previous;
    }

    static void endVisibilityPassThrough(boolean previous) {
        internalVisibilityChange.set(previous);
    }

    static void onKeyguardRootBound(View root) {
        if (root == null) return;
        synchronized (ORIGINAL_KEEP_SCREEN_ON) {
            if (!ORIGINAL_KEEP_SCREEN_ON.containsKey(root)) {
                ORIGINAL_KEEP_SCREEN_ON.put(root, root.getKeepScreenOn());
            }
        }
        applyKeepScreenOn(root);
        onViewAdded(root);
        scanViewTree(root);
        Log.i(TAG, "KEYGUARD_ROOT_BOUND class=" + root.getClass().getName()
                + " keepAwake=" + shouldKeepKeyguardAwake());
    }

    static int filterVisibility(View view, int requestedVisibility) {
        if (view == null || internalVisibilityChange.get()) return requestedVisibility;
        KNOWN_VIEWS.put(view, Boolean.TRUE);
        if (shouldHideView(view)) {
            synchronized (ORIGINAL_VISIBILITY) {
                Integer previous = ORIGINAL_VISIBILITY.get(view);
                // Do not replace the saved visible state with the nested super.setVisibility(INVISIBLE)
                // call made by an overridden SystemUI setVisibility implementation.
                if (previous == null || requestedVisibility != View.INVISIBLE) {
                    ORIGINAL_VISIBILITY.put(view, requestedVisibility);
                }
            }
            return View.INVISIBLE;
        }
        synchronized (ORIGINAL_VISIBILITY) {
            if (ORIGINAL_VISIBILITY.containsKey(view)) {
                ORIGINAL_VISIBILITY.put(view, requestedVisibility);
            }
        }
        return requestedVisibility;
    }

    static void scanViewTree(View view) {
        if (view == null) return;
        if (isScanRoot(view)) {
            synchronized (SCAN_ROOTS) { SCAN_ROOTS.add(view); }
        }
        onViewAddedShallow(view);
        if (isPhoneStatusBarRoot(view)) {
            applyStatusBarRootBackground(view);
            logStatusBarRootOnce(view);
        } else if (isStatusBarWindowRoot(view)) {
            applyStatusBarRootBackground(view);
        }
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
        if (isPhoneStatusBarRoot(view)) {
            applyStatusBarRootBackground(view);
            logStatusBarRootOnce(view);
        }
        if (isStatusBarWindowRoot(view)) {
            applyStatusBarRootBackground(view);
            rememberAndApplyKeepScreenOn(view);
        }

        if (!shouldHideView(view)) return;
        boolean firstSeen;
        synchronized (ORIGINAL_VISIBILITY) {
            firstSeen = !ORIGINAL_VISIBILITY.containsKey(view);
            if (firstSeen) ORIGINAL_VISIBILITY.put(view, view.getVisibility());
        }
        if (view.getVisibility() != View.INVISIBLE) {
            if (firstSeen) Log.i(TAG, "DECORATION_HIDDEN " + describe(view)
                    + " explicitClass=" + isExplicitlyHiddenClass(view));
            synchronized (HIDDEN_VIEWS_LOGGED) {
                if (!HIDDEN_VIEWS_LOGGED.contains(view)) {
                    HIDDEN_VIEWS_LOGGED.add(view);
                    Log.i(TAG, "TARGET_VIEW_HIDDEN class=" + view.getClass().getName()
                            + " id=" + resourceEntryName(view));
                }
            }
            setVisibilityInternally(view, View.INVISIBLE);
        }
    }

    private static void applyStatusBarRootBackground(View root) {
        if (root == null) return;
        boolean hideBackground = shouldHideStatusBarContent();
        if (hideBackground) {
            synchronized (ORIGINAL_STATUS_BAR_BACKGROUNDS) {
                if (!ORIGINAL_STATUS_BAR_BACKGROUNDS.containsKey(root)) {
                    ORIGINAL_STATUS_BAR_BACKGROUNDS.put(root, root.getBackground());
                }
            }
            if (root.getBackground() != null) {
                root.setBackgroundColor(Color.TRANSPARENT);
            }
        } else {
            Drawable original;
            boolean captured;
            synchronized (ORIGINAL_STATUS_BAR_BACKGROUNDS) {
                captured = ORIGINAL_STATUS_BAR_BACKGROUNDS.containsKey(root);
                original = ORIGINAL_STATUS_BAR_BACKGROUNDS.remove(root);
            }
            if (captured) root.setBackground(original);
        }
    }

    private static boolean markTargetLogged(View view) {
        synchronized (TARGET_ROOTS) {
            if (TARGET_ROOTS.contains(view)) return false;
            TARGET_ROOTS.add(view);
            return true;
        }
    }

    private static void logTargetOnce(View view, String source) {
        if (view == null || !markTargetLogged(view)) return;
        Log.i(TAG, "DIRECT_TARGET_VIEW source=" + source
                + " class=" + view.getClass().getName()
                + " visibility=" + view.getVisibility()
                + " id=" + resourceEntryName(view));
    }

    private static void logTargetTreeOnce(View root, String source) {
        if (root == null || !markTargetLogged(root)) return;
        Log.i(TAG, "DIRECT_TARGET_ROOT_FOUND source=" + source
                + " class=" + root.getClass().getName()
                + " visibility=" + root.getVisibility()
                + " id=" + resourceEntryName(root));
        dumpViewTree(root, 0, new int[]{0});
    }

    private static void rememberAndApplyKeepScreenOn(View view) {
        if (view == null) return;
        synchronized (ORIGINAL_KEEP_SCREEN_ON) {
            if (!ORIGINAL_KEEP_SCREEN_ON.containsKey(view)) {
                ORIGINAL_KEEP_SCREEN_ON.put(view, view.getKeepScreenOn());
            }
        }
        applyKeepScreenOn(view);
    }

    private static void logStatusBarRootOnce(View root) {
        synchronized (STATUS_BAR_ROOTS) {
            if (STATUS_BAR_ROOTS.contains(root)) return;
            STATUS_BAR_ROOTS.add(root);
        }
        Log.i(TAG, "STATUS_BAR_ROOT_FOUND class=" + root.getClass().getName()
                + " visibility=" + root.getVisibility()
                + " clickable=" + root.isClickable()
                + " enabled=" + root.isEnabled()
                + " touchHandlerPreserved=true");
        dumpViewTree(root, 0, new int[]{0});
    }

    private static void dumpViewTree(View view, int depth, int[] count) {
        if (view == null || count[0] >= 80 || depth > 8) return;
        count[0]++;
        Log.i(TAG, "STATUS_BAR_TREE " + describe(view)
                + " visibility=" + view.getVisibility()
                + " class=" + view.getClass().getName());
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        int children;
        try { children = group.getChildCount(); } catch (Throwable ignored) { return; }
        for (int i = 0; i < children && count[0] < 80; i++) {
            try { dumpViewTree(group.getChildAt(i), depth + 1, count); }
            catch (Throwable ignored) {}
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
        String entry = resourceEntryName(view);
        if (entry != null) name += "#" + entry;
        else if (view.getId() != View.NO_ID) name += "#id=" + view.getId();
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
        refreshKeyguardManagerState("config_changed");
        RuntimeConfig.State state = RuntimeConfig.state();
        Log.i(TAG, "CONFIG_REFRESH_APPLY enabled=" + state.enabled
                + " hideStatusIcons=" + state.hideStatusIcons
                + " disableTimeout=" + state.disableLockscreenTimeout
                + " disableAutoDim=" + state.disableLockscreenAutoDim);
        refreshAll();
        SystemUiKeepAlive.update("config_changed");
    }

    static void refreshAll() {
        ArrayList<View> scanRoots;
        synchronized (SCAN_ROOTS) { scanRoots = new ArrayList<>(SCAN_ROOTS); }
        for (View root : scanRoots) {
            if (root != null) {
                try { scanViewTree(root); }
                catch (Throwable error) { Log.w(TAG, "ROOT_RESCAN_FAILED " + describe(root), error); }
            }
        }

        ArrayList<View> knownViews;
        synchronized (KNOWN_VIEWS) {
            knownViews = new ArrayList<>(KNOWN_VIEWS.keySet());
        }

        int hiddenCount = 0;
        int restoredCount = 0;
        for (View view : knownViews) {
            if (view == null) continue;
            try {
                        if (isPhoneStatusBarRoot(view) || isStatusBarWindowRoot(view)) {
                    applyStatusBarRootBackground(view);
                }
                if (isStatusBarWindowRoot(view)) rememberAndApplyKeepScreenOn(view);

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
                        hiddenCount++;
                        Log.i(TAG, "DECORATION_VIEW_HIDDEN " + describe(view));
                    }
                } else if (original != null && view.getVisibility() != original) {
                    restoreVisibility(view, original);
                    restoredCount++;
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

        RuntimeConfig.State config = RuntimeConfig.state();
        Log.i(TAG, "DECORATION_REFRESH enabled=" + config.enabled
                + " hideSwitch=" + config.hideStatusIcons
                + " bootCompleted=" + BootSessionManager.isBootCompleted()
                + " statusBarState=" + statusBarState
                + " keyguardShowing=" + keyguardShowing
                + " keyguardManagerLocked=" + keyguardManagerLocked
                + " shouldBlank=" + shouldBlank()
                + " hideStatusBarContent=" + config.hideStatusIcons
                + " knownViews=" + knownViews.size()
                + " hiddenNow=" + hiddenCount
                + " restoredNow=" + restoredCount);
    }

    private static void restoreVisibility(View view, int visibility) {
        setVisibilityInternally(view, visibility);
        Log.i(TAG, "DECORATION_RESTORED " + describe(view));
    }

    private SystemUiDecorationController() {}
}
