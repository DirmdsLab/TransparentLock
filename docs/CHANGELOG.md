# Changelog

## v0.4.8 — ADB master-toggle control

- Added `adb/transparentlock.sh` with `on`, `off`, and `status` commands for controlling the existing master switch without opening the Control App.
- The ON command waits for `sys.boot_completed=1`, writes the current `boot_count` to `transparent_lock_last_boot_count_v1`, then sets `transparent_lock_enabled_v1=1` and sends the existing targeted SystemUI config-change broadcast. This preserves the per-boot opt-in rule while making an explicit ADB ON request effective immediately.
- The OFF command sets `transparent_lock_enabled_v1=0` and sends the same config-change broadcast.
- The status command reports the stored value and effective runtime state, accounting for boot completion and the per-boot marker.
- Added direct ADB command examples and troubleshooting notes to `docs/ADB_CONTROL.md` and the README.
- No SystemUI hooks, Power behavior, media keep-alive, visual handling, or Control App behavior changed from v0.4.7.
- Package remains `uwu.chitoge.systemuimods`; versionCode 14.

## v0.4.7 — targeted date and top status-bar drawing fix

- Rebased on v0.4.6 to retain its smoother behavior and existing power/media handling.
- Added a narrow `ViewGroup.dispatchDraw(Canvas)` fallback for `PhoneStatusBarView` and `KeyguardStatusBarView`, plus the lockscreen `FlexClockViewGroup`; suppressing only their child visuals while preserving the root touch path for Quick Settings swipe-down.
- Added targeted `TextView.setText(CharSequence)` hooks so a Keyguard date view is hidden again after SystemUI updates its date text; the existing direct date-view lifecycle hook remains in place. No global per-frame TextView drawing hook is installed.
- Added cached `KeyguardManager.isKeyguardLocked()` as a fallback for the decoration gate; it is refreshed only on status-bar/keyguard/config/root lifecycle events.
- Added `VISUAL_DRAW_SUPPRESSED`, `DATE_VIEW_CANDIDATE`, and `KEYGUARD_MANAGER_STATE` diagnostics.
- No navigation bar/gesture pill changes, no global alpha hook, no PowerManager sleep/wake hooks, no new wake lock, and no periodic polling.
- Package remains `uwu.chitoge.systemuimods`; versionCode 13.


## v0.4.4

- Master Transparent Lock is now a per-boot opt-in. `Settings.Global.boot_count` is compared with a stored marker; on a new boot the master `ENABLED` key is reset to `0`. Power takeover and appearance preferences remain persistent.
- RuntimeConfig observes the complete Settings.Global content URI, registers a SystemUI config-change receiver, and logs config source/boot state. Control App broadcasts a targeted config refresh after verified writes so toggles apply immediately without requiring OFF/ON cycling.
- Control App performs the boot-marker check before reading settings and explains that Transparent Lock must be manually enabled after each reboot.
- StatusBarState SHADE transitions no longer force `keyguardShowing=false`; KeyguardStateControllerImpl.isShowing() is also hooked as the authoritative Keyguard state.
- NavigationHandle is visually hidden using alpha=0, not INVISIBLE, preserving its view and gesture/input path. NavigationBarInflaterView and QuickswitchOrientedNavHandle are included in discovery.
- Additional diagnostics: BOOT_SESSION_RESET, CONFIG_OBSERVER_REGISTERED, CONFIG_BROADCAST_RECEIVED, CONFIG_SNAPSHOT, DECORATION_GATE, NAV_HANDLE_FOUND and NAV_HANDLE_VISUAL_HIDDEN.
- Package remains `uwu.chitoge.systemuimods`; versionCode 10.


## v0.4.3

- Use the device log to target the actual Android 16 view hierarchy: `KeyguardStatusBarView#keyguard_header`, `PhoneStatusBarView#status_bar_contents`, `FlexClockViewGroup`, `KeyguardIndicationArea`, and notification stack.
- Hide `status_bar_contents` as a single visual container while keeping `PhoneStatusBarView` and `StatusBarWindowView` visible, preserving the swipe-down touch path for Quick Settings.
- Hide the complete `KeyguardStatusBarView` header while the master feature and Hide Status & Navigation Indicators are enabled.
- Add the confirmed `NavigationHandle` and `NavigationBarView` hooks. The Hide Status & Navigation Indicators switch hides only the gesture pill; never hide `NavigationBarView` or change navigation input handling.
- Add direct handling for `NotificationStackScrollLayout` in addition to notification rows and heads-up status.
- Add `DECORATION_GATE` and `DECORATION_REFRESH` logs so the active setting/state gate and number of hidden/restored views can be diagnosed.
- Keep all visual changes conditional on Transparent Lock + Keyguard state. Turning the master switch off restores saved view visibility.
- Preserve existing Power, media keep-alive and screen-state hooks from v0.4.2; no new PowerManagerService hooks or wake-lock code added.
- Package remains `uwu.chitoge.systemuimods`; versionCode 9.

## v0.4.2

- Hook the target SystemUI classes confirmed in the supplied Android 16 SystemUI.apk: PhoneStatusBarView, KeyguardStatusBarView, FlexClockViewGroup, HeadsUpStatusBarView, ExpandableNotificationRow, StatusBarWindowView and charging/indication views.
- Add direct hooks for subclass overrides of setVisibility(int), specifically FlexClockViewGroup and KeyguardStatusBarView. The generic View.setVisibility hook alone did not catch these overrides.
- Re-scan status-bar, clock, Keyguard indication and Heads-up roots from their concrete binders/controllers and lifecycle methods.
- Hide ExpandableNotificationRow and HeadsUpStatusBarView while Transparent Lock is active, so heads-up notifications (including USB debugging and Download Manager notifications) do not appear over the transparent lockscreen.
- Preserve PhoneStatusBarView and StatusBarWindowView gesture roots; Quick Settings swipe-down, navigation and the authentication bouncer are not hidden.
- Mask WindowManagerService.isKeyguardLocked() and isKeyguardShowingAndNotOccluded() query results for application UIDs only; secure-state/authentication APIs remain unchanged.
- Add a guarded BroadcastQueueImpl.shouldSkipReceiver hook that suppresses SCREEN_OFF, SCREEN_ON and USER_PRESENT broadcasts to application UIDs only while Transparent Lock is enabled. System UIDs continue receiving these broadcasts.
- Add a public-API partial wake lock from the SystemUI process while the transparent lockscreen is showing and the display is off. It is acquired/released by screen state, Keyguard state and master switch. No PowerManagerService internal wake-lock/sleep methods are called.
- Apply the existing keep-screen-on setting to both the Keyguard root and StatusBarWindowView to improve lockscreen idle timeout/dim handling.
- Expand diagnostic logging for direct view hooks, hidden view classes, suppressed broadcasts and CPU keep-alive state. Control App log reader now captures up to 1000 lines.
- Package remains uwu.chitoge.systemuimods; versionCode 8.

## v0.4.1

- Hide the visual descendants of the actual `PhoneStatusBarView` root instead of relying only on a small list of resource IDs.
- Keep `PhoneStatusBarView` itself visible and preserve its touch handler so swipe-down can open Quick Settings.
- Make the status-bar window/root background transparent while the feature is active and restore the original background when disabled.
- Expand Keyguard matching for clock/date, owner information, indication text, charging estimates/animations, battery estimates, device-entry and lock icons.
- Add one-time status-bar view-tree diagnostics (`STATUS_BAR_ROOT_FOUND` and `STATUS_BAR_TREE`) to the existing debug log.
- Rename the Control App option to Hide Status Bar Content and clarify that the visual content is hidden, not the swipe gesture.
- No new system_server hooks, PowerManagerService hooks, wake locks, or manual sleep/wake calls added.

## 0.4.0

- Power press while already locked delegates to the original `PhoneWindowManager.powerPress()` implementation instead of manually invoking sleep APIs.
- Added Control App switches for status-bar indicator hiding, lockscreen timeout prevention and best-effort auto-dim prevention.
- Added SystemUI Keyguard-root `keepScreenOn` handling with restoration of the root's original flag.
- Added status-bar indicator matching for signal, Wi-Fi, battery, privacy and status notification icons while leaving the Quick Settings panel and swipe-down surface untouched.
- Added an in-app debug log reader and copy-to-clipboard action for the `TransparentLock` logcat tag.
- Added config, power, view-hide/restore and Keyguard-root diagnostics.
- Did not add partial wake locks or new PowerManagerService timeout/dim/sleep hooks.


## v0.4.6 — targeted top-bar and date fix

- Rebased on the previously smoother v0.4.4 source; does not include v0.4.5's broad alpha masking.
- Removed the global `View.setAlpha` hook and all NavigationHandle alpha changes.
- The bottom white home/gesture indicator is not modified.
- Added the device-confirmed `VariableDateView` view and `VariableDateViewController.onViewAttached` lifecycle targets.
- Reapplies KeyguardStatusBarView hiding after its `updateVisibilities()` and controller `updateViewState()` calls.
- Keeps PhoneStatusBarView/StatusBarWindowView roots and Quick Settings swipe-down intact.
- Renamed the appearance switch to `Hide Top Status Bar Icons`.
