# Implementation notes — v0.4.4

## Baseline and target

- Based on v0.4.1, retaining the previously working transparent scrim and Keyguard visibility behavior.
- Package: `uwu.chitoge.systemuimods`.
- Vector / LibXposed API 102.
- Device guard: Android API 35+ and X1101B identity.
- The uploaded `SystemUI.apk` was inspected for concrete Android 16 classes and overrides.
- No direct edits to `services.jar` or `SystemUI.apk`.

## Concrete SystemUI hooks

The v0.4.1 generic `View.setVisibility(int)` hook did not catch subclasses that override that method. The uploaded SystemUI DEX confirms that both `FlexClockViewGroup` and `KeyguardStatusBarView` declare their own `setVisibility(int)`. v0.4.2 hooks those concrete overrides and uses a thread-local pass-through around the original call to avoid nested hook recursion.

Concrete view/controller targets include:

- `PhoneStatusBarView` and `PhoneStatusBarViewController.onViewAttached`
- `KeyguardStatusBarView` and `KeyguardStatusBarViewController.onViewAttached`
- `FlexClockViewGroup`, `FlexClockTextView`, `DigitalClockTextView`, `KeyguardClockViewBinder.addClockViews`
- `KeyguardIndicationArea`, `KeyguardIndicationTextView`, `KeyguardIndicationAreaBinder.bind`
- `HeadsUpStatusBarView`, `HeadsUpAppearanceController.onViewAttached`
- `ExpandableNotificationRow`
- `StatusBarWindowView`
- `WirelessChargingAnimation.WirelessChargingView`

`PhoneStatusBarView` and `StatusBarWindowView` gesture roots are kept visible. Their visual children are hidden while status content hiding is enabled. Quick Settings descendants are explicitly excluded. `KeyguardStatusBarView` is hidden only when Hide Status Bar Content is enabled. Clock, indication, charging, Heads-up and notification-row views are hidden while Transparent Lock is active.

## App display-state masking

The uploaded `services.jar` contains `BroadcastQueueImpl.shouldSkipReceiver(BroadcastProcessQueue, BroadcastRecord, int)` returning `String`, and `BroadcastRecord.getReceiverUid(Object)`. v0.4.2 checks the exact target method signature before installing a protective hook. While Transparent Lock is enabled, it returns a skip reason for `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON` and `ACTION_USER_PRESENT` when the receiver UID is an application UID (>= 10000). Core system UIDs are not filtered. If the record, receiver or UID cannot be resolved, the callback fails open and delegates to the original method.

The existing Binder hooks continue to report interactive/display-interactive to application UIDs. `WindowManagerService.isKeyguardLocked()` and `isKeyguardShowingAndNotOccluded()` also report false to application UIDs while enabled; `isKeyguardSecure()` and authentication APIs are not modified. The new broadcast mask does not suppress display callbacks delivered through other APIs.

## CPU keep-alive

`SystemUiKeepAlive` uses `PowerManager.PARTIAL_WAKE_LOCK` through the public API from the SystemUI process. It registers for `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON` and `ACTION_USER_PRESENT`. The lock is acquired only when:

- Transparent Lock is enabled;
- Keyguard UI is showing; and
- the physical display is off.

It is released on screen-on, user-present, Keyguard dismissal, master switch OFF or SystemUI process death. No PowerManagerService internal wake-lock API is called. This can increase battery use while display is off.

## Brightness/timeout

The existing `keepScreenOn` behavior is applied to both the Keyguard root and `StatusBarWindowView`. Both controls default ON on a fresh install. It remains a best-effort window flag; it does not override adaptive brightness sensors or vendor brightness algorithms.

## Power button

The Power hook remains unchanged from v0.4.1: first press while awake/unlocked requests Keyguard using `lockNow(null)`; when already locked or display asleep, it delegates to native `PhoneWindowManager.powerPress()`.

## Diagnostics

The module logs direct hook installation, concrete view lifecycle, hidden target class/resource IDs, Keyguard query masking, screen-state broadcast suppression and CPU wake-lock acquire/release. The Control App log reader reads up to 1000 `TransparentLock` lines.

## Stability notes

- All newly installed hooks use `ExceptionMode.PROTECTIVE` and signature checks.
- Broadcast callback fails open if any record/receiver/UID lookup fails.
- No new hook is added inside PowerManagerService sleep/dim/timeout methods.
- No manual `goToSleep()`/`sleepDefaultDisplayFromPowerButton()` call is added.
- Device build and runtime testing are still required; this revision has not been compiled or tested on the tablet by the assistant.


## v0.4.4 runtime configuration and reboot semantics

The master `Transparent Lock` preference is now a per-boot opt-in. `BootSessionManager` reads `Settings.Global.boot_count` (with `sys.boot_count` as a fallback), compares it with `transparent_lock_last_boot_count_v1`, and clears `transparent_lock_enabled_v1` when the boot count changes. The runtime gate also requires a completed boot and a matching boot marker, so a stale persistent ON value is not applied during startup. Power takeover and appearance preferences remain persistent.

`RuntimeConfig` observes the complete `Settings.Global.CONTENT_URI` and registers two dynamic receivers in the SystemUI process: a targeted configuration-refresh action and `BOOT_COMPLETED`. `RootShell.writeBoolean` verifies the settings write and sends the targeted refresh broadcast to `com.android.systemui`. This is intended to make manual ON/OFF changes apply immediately rather than requiring a second toggle. Logs include `BOOT_SESSION_RESET`, `CONFIG_OBSERVER_REGISTERED`, `CONFIG_BROADCAST_RECEIVED`, `CONFIG_SNAPSHOT`, and `CONFIG_REFRESH_APPLY`.

`SystemUiDecorationController` no longer clears its Keyguard state solely because `StatusBarState` changes to SHADE. `KeyguardStateControllerImpl.isShowing()` is hooked as the authoritative Keyguard visibility signal. The navigation gesture handle is alpha-hidden rather than set INVISIBLE so its View/input path remains intact.
