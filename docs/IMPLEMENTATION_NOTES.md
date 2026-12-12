# Implementation notes

## Runtime hook map

| Process | Target | Purpose |
|---|---|---|
| `system_server` | `KeyguardController.checkKeyguardVisibility(ActivityRecord)` | Returns visible for ActivityRecords on the display while Keyguard is showing and the feature is enabled. |
| `system_server` | `KeyguardController.updateKeyguardSleepToken(DisplayContent)` | On the default display, skips the non-AOD Keyguard sleep-token update and attempts to remove an existing `keyguard` token. |
| `system_server` | `PhoneWindowManager.powerPress(long,int,int)` | When takeover is enabled, the first short press while awake and unlocked calls `lockNow(null)` and suppresses the normal sleep action. If already locked, the normal action runs. |
| `system_server` | `PowerManagerService$BinderService.isInteractive()` | Reports interactive to ordinary application UIDs while the feature is enabled. |
| `system_server` | `PowerManagerService$BinderService.isDisplayInteractive(int)` | Reports display 0 interactive to ordinary application UIDs while enabled. |
| `com.android.systemui` | `ScrimController.updateScrimColor(View,float,int)` | Forces the lockscreen scrim alpha to zero only in idle `KEYGUARD` state, not while the bouncer is visible. |

## Device guard

Hooks are installed only when:

- `Build.VERSION.SDK_INT >= 36`,
- `X1101B` appears in the combined model/device/product/fingerprint properties, and
- `23.2` appears in the GSI display/Lineage build identity.

This is intentionally fail-closed. If the tablet exposes a different product property, update `DeviceGuard.java` only after confirming the actual `getprop` output.

## Configuration keys

- `transparent_lock_enabled_v1`
- `transparent_lock_power_takeover_v1`

The control app writes them with `su -c settings put global ...`. The injected processes read them through `Settings.Global` and register a `ContentObserver` to refresh the in-memory state when either key changes.

## Safety invariants

- No hook calls `dismissKeyguard`, `keyguardGoingAway`, `verifyUnlock`, or any credential API.
- No PIN/password/pattern value is read or changed.
- Power takeover does not replace long-press or multi-press behavior.
- Hook failures fall back to the original method wherever possible.
- Original system APK/JAR files are not modified.

## Known limitation

The display's physical OFF state cannot be completely hidden from every Android API and app. This implementation masks the PowerManager interactive queries and attempts to preserve Activity visibility, but it does not suppress screen-off broadcasts or override app-specific lifecycle, DRM, codec, sensor, or vendor power policies.
