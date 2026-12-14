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


## v0.4.6 targeted changes

This build is based on the v0.4.4 project. It removes the global View.setAlpha hook and does not hook or modify NavigationHandle/NavigationBarView. The bottom white home/gesture indicator is intentionally left alone.

The added date targets are `com.android.systemui.statusbar.policy.VariableDateView` and its `VariableDateViewController.onViewAttached` lifecycle. `KeyguardStatusBarView.updateVisibilities()` and `KeyguardStatusBarViewController.updateViewState()` trigger a targeted refresh so the top carrier/signal/battery row is hidden again if SystemUI re-shows it. The existing PhoneStatusBarView touch root remains visible; its visual content is hidden using the existing v0.4.4 visibility path, preserving swipe-down Quick Settings.

No broad alpha masking, no NavigationHandle manipulation, no new PowerManager hooks, and no changes to media keep-alive behavior are included.


## v0.4.7 targeted visual suppression

The supplied device hierarchy showed `PhoneStatusBarView` and `KeyguardStatusBarView` roots with their content still visible in the previous diagnostic capture. v0.4.7 adds a narrowly filtered draw-stage fallback: `ViewGroup.dispatchDraw(Canvas)` is skipped only when the target instance is exactly `PhoneStatusBarView` or `KeyguardStatusBarView`, the master Transparent Lock switch is active, Keyguard is showing, and Hide Top Status Bar Icons is enabled. The root views remain visible and their touch handlers are not changed, so the status-bar swipe-down path remains available. Quick Settings panel views are not targets.

The date fix uses the existing view-visibility target plus targeted `TextView.setText(CharSequence)` and `TextView.setText(CharSequence, BufferType)` callbacks. When a Keyguard-owned date TextView receives its date text, the callback re-runs the narrow visibility decision and hides that view. No global per-frame TextView draw hook is installed.

The decoration gate now also caches `KeyguardManager.isKeyguardLocked()` as a fallback if StatusBarState changes to SHADE while Keyguard is still locked. The query is refreshed on status-bar/keyguard/config and target-root events, not on every draw frame.

The implementation deliberately does not hook NavigationBarView, NavigationHandle, View.setAlpha globally, PowerManagerService sleep/wake internals, or add polling. The bottom white launcher/home indicator remains untouched. Runtime behavior still requires device testing; the draw hooks are a targeted fallback, not a guarantee until confirmed by `VISUAL_DRAW_SUPPRESSED` and screenshot evidence.


### SystemUI DEX method-shape confirmation

The supplied `SystemUI.apk` DEX metadata was inspected for the exact target classes. `VariableDateView` extends `android.widget.TextView` and declares `onMeasure` but does not declare `onDraw`; therefore the date refresh hook is placed on `TextView.setText` (and the existing view lifecycle/visibility path), rather than relying on a nonexistent `VariableDateView.onDraw`. `PhoneStatusBarView` extends `FrameLayout` and does not declare `dispatchDraw`, so the narrow fallback hooks the inherited `ViewGroup.dispatchDraw`. `KeyguardStatusBarView` extends `RelativeLayout`. `FlexClockViewGroup` extends `ViewGroup` and declares `onDraw`, so its direct `onDraw` plus inherited child dispatch are suppressed only while the transparent Keyguard gate is active.


## v0.4.8 Quick Settings tile

`TransparentLockTileService` is a normal app-side Android `TileService`; it does not run inside SystemUI and does not add new Xposed hooks. The tile reads and writes the same `Settings.Global` master key as the Control App and ADB helper. Reads/writes use the existing `RootShell` helper because the master key is protected. The tile broadcasts the existing `CONFIG_CHANGED` action through `RootShell.writeBoolean`, so the SystemUI observer refreshes the existing runtime state. The tile observes only the master key URI while Quick Settings is listening and unregisters the observer when listening stops.

Turning the master switch ON marks the current boot count before writing `ENABLED=1`; it refuses to enable before `sys.boot_completed=1`. The existing boot-session manager still resets the master to OFF on the next boot. Power takeover and appearance preferences are unchanged.
