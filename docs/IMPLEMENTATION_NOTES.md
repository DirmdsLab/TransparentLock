# Implementation notes

- Control app package ID: `uwu.chitoge.systemuimods`.
- Source version: `0.3.0`.

## Runtime hook map

| Process | Target | Purpose |
|---|---|---|
| `system_server` | `KeyguardController.checkKeyguardVisibility(ActivityRecord)` | Keeps the default-display Activity visible while Keyguard is showing and the feature is enabled; also updates the tracked Keyguard state. |
| `system_server` | `KeyguardController.setKeyguardShown(int,boolean,boolean)` | Tracks actual Keyguard showing transitions for the timeout and power hooks. |
| `system_server` | `KeyguardController.updateKeyguardSleepToken(DisplayContent)` | On the default display, skips the non-AOD Keyguard sleep-token update and attempts to remove an existing `keyguard` token. |
| `system_server` | `PhoneWindowManager.powerPress(long,int,int)` | First short press while awake/unlocked requests `lockNow(null)`. A short press while already locked is delegated to the native power policy. |
| `system_server` | `PhoneWindowManager.interceptPowerKeyDown(KeyEvent,boolean,boolean)` | Clears a stale handled flag on a screen-off Power press so Android's native wake path can proceed. |
| `system_server` | `PowerManagerService.getScreenOffTimeoutLocked(long,long)` | Applies a long finite timeout only while TransparentLock and the lockscreen-timeout option are enabled and Keyguard is showing. |
| `system_server` | `PowerManagerService.getDefaultGroupScreenOffTimeoutOverrideLocked(long,long)` | Keeps the default display from reapplying a face-down/override timeout while the lockscreen-timeout option is active. |
| `system_server` | `PowerManagerService.getScreenDimDurationLocked(long)` | Returns zero dim duration while the auto-dim option is enabled and Keyguard is showing. |
| `system_server` | `PowerManagerService.goToSleepInternal(IntArray,long,int,int)` | Acquires a temporary partial CPU wake lock for a Power-button sleep while TransparentLock is active and Keyguard is showing. |
| `system_server` | `PowerManagerService.wakePowerGroupLocked(...)` | Releases the temporary CPU wake lock when the default display wakes. |
| `system_server` | `PowerManagerService$BinderService.isInteractive()` | Reports interactive to ordinary application UIDs while the feature is enabled. |
| `system_server` | `PowerManagerService$BinderService.isDisplayInteractive(int)` | Reports display 0 interactive to ordinary application UIDs while enabled. |
| `com.android.systemui` | `StatusBarStateControllerImpl.setState(int,...)` | Tracks `KEYGUARD` and `SHADE_LOCKED` states so decoration suppression is limited to locked UI. |
| `com.android.systemui` | `KeyguardStateControllerImpl.setShowing(boolean)` / `setShowingLocked(boolean)` | Tracks Keyguard showing state directly. |
| `com.android.systemui` | `View.setVisibility(int)` and `ViewGroup.addView(...)` | Suppresses known lockscreen decoration views while locked and restores their original/latest visibility when disabled or unlocked. |
| `com.android.systemui` | `KeyguardRootViewBinder.bind` and layout callbacks | Re-scans dynamic lockscreen children after binding/layout changes. |
| `com.android.systemui` | `KeyguardClockViewBinder.addClockViews` / `applyConstraints` | Hides actual small/large FlexClock plugin views and re-applies suppression after constraint updates. |
| `com.android.systemui` | `KeyguardIndicationAreaBinder.bind` / `KeyguardIndicationController` indication methods | Hides lockscreen indication text, including charging estimate and battery-full ETA. |
| `com.android.systemui` | `SharedNotificationContainerBinder.bind` / `SharedNotificationContainer.addNotificationStackScrollLayout(View)` | Hides the lockscreen notification container and stack. |
| `com.android.systemui` | `BlurUtils.blurRadiusOfRatio(float)` / `blurRadiusOfRatioForAod(float)` | Returns zero blur radius while the transparent lockscreen is active. |
| `com.android.systemui` | `ScrimView.setViewAlpha(float)` | Forces only background/notification scrims transparent; the front/bouncer scrim is not targeted. |
| `com.android.systemui` | `ScrimController.updateScrimColor(View,float,int)` | Legacy fallback for builds using the older scrim path. |

## Control settings

- `transparent_lock_enabled_v1`
- `transparent_lock_power_takeover_v1`
- `transparent_lock_disable_timeout_v1` (default `1`)
- `transparent_lock_disable_auto_dim_v1` (default `1`)

The control app writes them with `su -c settings put global ...`. The injected processes read them through `Settings.Global` and register a `ContentObserver`. When lockscreen power options change while Keyguard is showing, the system-server process sends a guarded user-activity update so PowerManagerService recomputes the policy immediately.

## Lock screen visual policy

When Transparent Lock is ON and the status-bar/Keyguard state is locked, the module hides:

- dynamic small and large clock plugin views, clock/date/weather/Smartspace;
- notification stack, shared notification container, and notification icons;
- keyguard status icons/carrier row;
- Keyguard indication area/text, including battery charging estimate and full-charge ETA;
- lock/fingerprint indication and bottom shortcuts.

The module does not hide `KeyguardRootView`, swipe/touch handling, the credential bouncer/security container, navigation bar, or Quick Settings surfaces. Quick Settings remains available; notification cards are hidden while Transparent Lock is active.

When Transparent Lock is OFF or Keyguard is no longer showing, tracked view visibility is restored to the latest state requested by SystemUI.

## Power and media behavior

- First Power short press while unlocked and takeover is enabled calls `PhoneWindowManager.lockNow(null)` and does not explicitly request sleep.
- A later short press while Keyguard is showing calls through the original `PhoneWindowManager.powerPress()` implementation. The stock Android policy decides the screen-off action.
- A Power press while the display is off is allowed through the native `interceptPowerKeyDown()` wake path. The hook only clears a stale handled flag before the native method evaluates the event.
- After a Power-button sleep while Keyguard is showing, a partial CPU wake lock is acquired for up to two hours and released on default-display wake, Keyguard dismissal, or TransparentLock OFF. It can reduce CPU-suspend-related playback stutter but does not keep the GPU/display pipeline rendering while the physical panel is off.

## Device guard

Hooks are installed only when:

- `Build.VERSION.SDK_INT >= 35`, and
- `X1101B` appears in the combined model/device/product/fingerprint identity.

The runtime SDK and ROM display/Lineage properties are written to the `TransparentLock` log. The supplied `23.2` GSI label is diagnostic rather than a hard gate because vendor and system build properties may expose different strings.

## Safety invariants

- No hook calls `dismissKeyguard`, `keyguardGoingAway`, `verifyUnlock`, or any credential API.
- No PIN/password/pattern value is read or changed.
- Power takeover does not replace long-press or multi-press behavior.
- Hook failures fall back to the original method wherever possible.
- Original system APK/JAR files are not modified.

## Known limitations

- The display's physical OFF state cannot be completely hidden from every Android API or app. The module masks PowerManager interactive queries and attempts to preserve Activity visibility, but it does not suppress screen-off broadcasts or override app-specific lifecycle, DRM, codec, sensor, or vendor power policies.
- The partial CPU wake lock can increase battery use while the panel is off. It is capped at two hours as a safety measure.
- The timeout hooks are based on Android 16 PowerManagerService method shapes and may need adaptation if the target GSI/vendor build has changed signatures or behavior.
- The hooks depend on the active Keyguard/SystemUI path in the target ROM. Runtime logs confirm which hooks install and execute.
- This source revision has not been compiled or tested on the tablet.
