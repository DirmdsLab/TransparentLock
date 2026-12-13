# v0.4.3 log analysis

This note is based on the user-provided `transparentlock-debug.txt` and `statusbar.txt`.

## Evidence in the supplied debug log

- `STATUS_BAR_STATE -1 -> 1` is emitted, so the StatusBarState hook observed state `1`.
- `KeyguardStatusBarView#keyguard_header` was still `visibility=0`.
- `PhoneStatusBarView#status_bar_contents` was still `visibility=0`.
- Its children were still visible, including `Clock#clock`, `notification_icon_area`, `system_icons`, `statusicons`, and LineageOS network-traffic views.
- `FlexClockViewGroup` and all four `FlexClockTextView` children were still `visibility=0`.
- `KeyguardIndicationArea` and `keyguard_indication_text` were still `visibility=0`.
- `ExpandableNotificationRow` was observed being created.
- The log contained no `DECORATION_VIEW_HIDDEN` or `TARGET_VIEW_HIDDEN` messages for these elements.

This means the old build discovered the relevant views but did not apply its hide decision. The old log also did not include a configuration/gate snapshot, so it could not distinguish a disabled master setting from a stale/incorrect Keyguard gate.

## Evidence in statusbar dump

The supplied `statusbar.txt` reports `mDisabled1=0x1000000`, `mDisabled2=0`, and two disable records. This is not a blanket visual hide of the status bar hierarchy. The implementation therefore uses view-level visibility and does not disable the status-bar window or its swipe handler.

## v0.4.3 behavior

- Hide `status_bar_contents` and its visual children while preserving `PhoneStatusBarView`.
- Hide `KeyguardStatusBarView#keyguard_header` while Hide Status & Navigation Indicators is enabled.
- Hide the lockscreen `FlexClockViewGroup`, Keyguard indication area, heads-up rows and `NotificationStackScrollLayout`.
- Hide only `NavigationHandle` (the gesture pill), not `NavigationBarView`.
- Keep Quick Settings descendants and the status-bar/nav-bar gesture roots visible.
- Restore saved original visibility when Transparent Lock is turned off.
- Log `CONFIG_SNAPSHOT`, `DECORATION_GATE`, `DECORATION_VIEW_HIDDEN`, and `DECORATION_REFRESH` to expose the active gate and actual hide operations.

The module does not hide the full status-bar or navigation-bar windows, and does not call `StatusBarManager.disable()` to block Quick Settings.


## v0.4.4 follow-up

The v0.4.3 log proved that the view tree was discovered, but it did not contain the expected `CONFIG_SNAPSHOT`, `DECORATION_GATE`, `DECORATION_REFRESH`, or hide-operation lines. That means the previous log could not prove that the runtime master setting was true inside SystemUI when the view pass ran. v0.4.4 adds a whole-Settings.Global observer plus a targeted SystemUI config broadcast after Control App writes, and logs the runtime gate at refresh time.

The master switch is now a per-boot opt-in: `Settings.Global.boot_count` is compared with `transparent_lock_last_boot_count_v1`. On a new boot, the persisted master key is reset to 0; the user must manually enable it after Android has completed boot. Other preferences are retained.
