# Implementation notes — v0.4.0

## Baseline

- Derived from the v0.3.1 safe rollback source, whose runtime hooks were restored to the previously working v0.2.1 implementation.
- Package: `uwu.chitoge.systemuimods`.
- API: LibXposed 102.
- Device guard: Android API 35+ and X1101B identity.
- No direct edits to `services.jar` or `SystemUI.apk`.

## Hook map

| Process | Target | Purpose |
|---|---|---|
| `system_server` | `KeyguardController.checkKeyguardVisibility(ActivityRecord)` | Preserves visibility for activities on default display while Keyguard is showing and Transparent Lock is enabled. |
| `system_server` | `KeyguardController.updateKeyguardSleepToken(DisplayContent)` | Retains the baseline Keyguard sleep-token behavior from v0.2.1. |
| `system_server` | `PhoneWindowManager.powerPress(long,int,int)` | First short press with takeover calls `lockNow(null)`. If already locked or display is not awake, it delegates to the original method using `chain.proceed()`. It no longer manually invokes `sleepDefaultDisplayFromPowerButton()` or `goToSleep()` from inside the hook. |
| `system_server` | `PowerManagerService$BinderService.isInteractive()` | Reports interactive to ordinary app UIDs while enabled, retaining the baseline behavior. |
| `system_server` | `PowerManagerService$BinderService.isDisplayInteractive(int)` | Reports display 0 interactive to ordinary app UIDs while enabled, retaining the baseline behavior. |
| `com.android.systemui` | `StatusBarStateControllerImpl.setState(int,...)` | Tracks SHADE, KEYGUARD and SHADE_LOCKED states. |
| `com.android.systemui` | `KeyguardStateControllerImpl.notifyKeyguardChanged()` | Secondary Keyguard visibility state source. |
| `com.android.systemui` | `View.setVisibility(int)` and `ViewGroup.addView(...)` | Hides known lockscreen decorations and optional status indicators, remembering visibility for restoration. |
| `com.android.systemui` | `KeyguardRootViewBinder.bind(...)` | Scans the Keyguard root and applies window-level `keepScreenOn` when either awake setting is enabled. |
| `com.android.systemui` | `KeyguardRootViewBinder$OnLayoutChange.onLayoutChange(...)` | Re-scans dynamic lockscreen children. |
| `com.android.systemui` | `KeyguardClockViewBinder.addClockViews/applyConstraints` | Re-scans clock hierarchy after dynamic creation/constraint changes. |
| `com.android.systemui` | `SharedNotificationContainer.addNotificationStackScrollLayout(...)` | Hides notification stack. |
| `com.android.systemui` | `BlurUtils.blurRadiusOfRatio*` | Returns zero blur radius while transparent lockscreen is active. |
| `com.android.systemui` | `ScrimView.setViewAlpha(float)` | Forces background/notification scrims transparent; front/bouncer scrim is not targeted. |
| `com.android.systemui` | Legacy `ScrimController.updateScrimColor(...)` | Compatibility fallback for older scrim path. |

## Status bar indicators

The new `transparent_lock_hide_status_icons_v1` setting defaults to ON. When active on Keyguard, the controller hides known status-bar indicator containers and views for mobile signal, Wi-Fi, battery, clock/status icons, privacy and notification indicators. It does not hide the status bar root, Keyguard root, shade root, Quick Settings panel, QS tiles, gesture surfaces, navigation bar or authentication bouncer.

When status becomes SHADE_LOCKED during swipe-down, the status indicators remain hidden but the Quick Settings panel itself is not targeted. When Transparent Lock is OFF or Keyguard is dismissed, original/latest visibility values are restored.

## Lockscreen timeout and auto-dim

Settings keys:

- `transparent_lock_disable_timeout_v1`
- `transparent_lock_disable_auto_dim_v1`

The SystemUI Keyguard root receives `View.setKeepScreenOn(true)` while Transparent Lock is active and either option is enabled. Its original `isKeepScreenOn()` value is remembered and restored when the feature/Keyguard condition ends.

Android's window-level keep-screen-on flag is not an independent switch for screen timeout versus dim. Therefore the two controls are best-effort and may overlap. This implementation intentionally does not hook PowerManagerService timeout/dim internals and does not acquire a partial wake lock.

## Power behavior

No new PowerManagerService hook, wake-lock controller, or explicit `goToSleep()` call was added in this revision. The locked-screen Power press delegates to the original `PhoneWindowManager.powerPress()` body. This is intended to retain native sleep/wake sequencing and avoid re-entrant manual sleep calls.

## Logging

Tag: `TransparentLock`.

The Control App's Debug log panel executes a bounded root `logcat` query:

```bash
logcat -d -v threadtime -t 350 TransparentLock:V '*:S'
```

The panel can load and copy logs. It does not clear logcat or upload information.

## Configuration keys

- `transparent_lock_enabled_v1`
- `transparent_lock_power_takeover_v1`
- `transparent_lock_hide_status_icons_v1` (default 1)
- `transparent_lock_disable_timeout_v1`
- `transparent_lock_disable_auto_dim_v1`

Injected processes use `Settings.Global` and a `ContentObserver` to refresh state. The app writes settings through root shell.

## Stability constraints

- No partial wake lock.
- No new hooks inside PowerManagerService timeout/dim/sleep methods.
- No manual `goToSleep()` or `sleepDefaultDisplayFromPowerButton()` invocation from the Power hook.
- Hook exception mode remains protective.
- No Keyguard dismissal or credential API calls.
