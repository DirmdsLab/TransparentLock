# Implementation notes

- Control app package ID: `uwu.chitoge.systemuimods`.
- Source version: `0.2.0`.

## Runtime hook map

| Process | Target | Purpose |
|---|---|---|
| `system_server` | `KeyguardController.checkKeyguardVisibility(ActivityRecord)` | Returns visible for ActivityRecords on the default display while Keyguard is showing and the feature is enabled. |
| `system_server` | `KeyguardController.updateKeyguardSleepToken(DisplayContent)` | On the default display, skips the non-AOD Keyguard sleep-token update and attempts to remove an existing `keyguard` token. |
| `system_server` | `PhoneWindowManager.powerPress(long,int,int)` | When takeover is enabled, the first short press while awake and unlocked calls `lockNow(null)` without running the normal sleep action. A second short press while already locked requests the normal Power-button sleep path. |
| `system_server` | `PowerManagerService$BinderService.isInteractive()` | Reports interactive to ordinary application UIDs while the feature is enabled. |
| `system_server` | `PowerManagerService$BinderService.isDisplayInteractive(int)` | Reports display 0 interactive to ordinary application UIDs while enabled. |
| `com.android.systemui` | `StatusBarStateControllerImpl.setState(int,...)` | Tracks `KEYGUARD` and `SHADE_LOCKED` states so decoration suppression is limited to locked UI. |
| `com.android.systemui` | `KeyguardStateControllerImpl.notifyKeyguardChanged()` | Secondary source for whether Keyguard is showing. |
| `com.android.systemui` | `View.setVisibility(int)` and `ViewGroup.addView(...)` | Suppresses known lockscreen decoration views while locked and restores their original/latest visibility when disabled or unlocked. |
| `com.android.systemui` | `KeyguardRootViewBinder.bind` and `KeyguardRootViewBinder$OnLayoutChange.onLayoutChange` | Re-scans dynamic lockscreen children after binding/layout changes. |
| `com.android.systemui` | `KeyguardClockViewBinder.addClockViews` / `applyConstraints` | Re-applies clock suppression after dynamic clock creation and constraint updates. |
| `com.android.systemui` | `SharedNotificationContainer.addNotificationStackScrollLayout(View)` | Suppresses the lockscreen notification stack. |
| `com.android.systemui` | `BlurUtils.blurRadiusOfRatio(float)` / `blurRadiusOfRatioForAod(float)` | Returns zero blur radius while the transparent lockscreen is active. |
| `com.android.systemui` | `ScrimView.setViewAlpha(float)` | Forces only the background/notification scrims transparent; the front/bouncer scrim is not targeted. |
| `com.android.systemui` | `ScrimController.updateScrimColor(View,float,int)` | Legacy fallback for builds using the older scrim path. |

## Lock screen visual policy

When Transparent Lock is ON and the status-bar state is `KEYGUARD` or `SHADE_LOCKED`, the module hides known lockscreen decorations:

- clock and date/weather/Smartspace views;
- notification stack and AOD notification icons;
- keyguard status icons/carrier row;
- lock/fingerprint indication and bottom shortcuts.

The module does not hide `KeyguardRootView`, swipe/touch handling, the credential bouncer/security container, navigation bar, or Quick Settings surfaces. The Quick Settings surface remains available; notification cards are hidden while Transparent Lock is active.

When Transparent Lock is OFF or status-bar state returns to `SHADE`, the module restores each tracked view's original/latest visibility value.

## Device guard

Hooks are installed only when:

- `Build.VERSION.SDK_INT >= 35`, and
- `X1101B` appears in the combined model/device/product/fingerprint identity.

The runtime SDK and ROM display/Lineage properties are written to the `TransparentLock` log. The supplied `23.2` GSI label is diagnostic rather than a hard gate because vendor and system build properties may expose different strings.

## Configuration keys

- `transparent_lock_enabled_v1`
- `transparent_lock_power_takeover_v1`

The control app writes them with `su -c settings put global ...`. The injected processes read them through `Settings.Global` and register a `ContentObserver` to refresh in-memory state when either key changes.

## Safety invariants

- No hook calls `dismissKeyguard`, `keyguardGoingAway`, `verifyUnlock`, or any credential API.
- No PIN/password/pattern value is read or changed.
- Power takeover does not replace long-press or multi-press behavior.
- Hook failures fall back to the original method wherever possible.
- Original system APK/JAR files are not modified.

## Known limitations

- The display's physical OFF state cannot be completely hidden from every Android API or app. This implementation masks the PowerManager interactive queries and attempts to preserve Activity visibility, but it does not suppress screen-off broadcasts or override app-specific lifecycle, DRM, codec, sensor, or vendor power policies.
- The hooks depend on the active Keyguard/SystemUI path in the target ROM. The uploaded DEX contains the targeted class symbols, but only the device log can confirm which hooks are reached at runtime.
- This source revision has not been compiled or tested on the tablet.
