# TransparentLock v0.4.4

Android 16 / Vector / LibXposed API 102 module for Infinix X1101B. The project builds one Control APK and hooks `system_server` plus `com.android.systemui`. It does not patch `services.jar` or `SystemUI.apk`.

- Application ID: `uwu.chitoge.systemuimods`
- Version: `0.4.4` (versionCode 10)
- Target device guard: X1101B, Android API 35 or newer
- Module entrypoint: `uwu.chitoge.systemuimods.TransparentLockModule`
- Vector scopes: `system`, `com.android.systemui`

## 1. Control settings

| Setting | Default | Behavior |
|---|---:|---|
| Transparent Lock | OFF after every reboot | Per-boot master switch. It is cleared on each new boot and must be manually turned ON after startup. OFF leaves Android's normal lockscreen behavior. |
| Take Over Power Button | OFF | First short press while unlocked requests Keyguard without sleeping the display. A later press while locked delegates to native Android `powerPress`. |
| Hide Status & Navigation Indicators | ON | Hides carrier, clock/date, signal, Wi-Fi, battery, privacy, notification icons and the navigation gesture pill visually. Status-bar swipe-down and navigation gestures remain active. |
| Disable Lockscreen Timeout | ON (new install) | Applies `View.setKeepScreenOn(true)` to the Keyguard root and StatusBarWindowView while Transparent Lock is visible. |
| Disable Lockscreen Auto-Dim | ON (new install) | Uses the same window-level keep-awake behavior. Android does not expose a safe independent per-window switch for idle dim on this target; these controls can overlap. |

## 2. Visual behavior

The target SystemUI classes were confirmed in the supplied `SystemUI.apk`. v0.4.4 uses concrete view roots, lifecycle rescans and an explicit settings-change signal instead of relying only on a one-time visibility pass:

- `PhoneStatusBarView`: hide the `status_bar_contents` visual container and its visual descendants while preserving the `PhoneStatusBarView` root and swipe-down handler.
- `KeyguardStatusBarView`: hide the complete `keyguard_header` carrier/status-indicator header when Hide Status & Navigation Indicators is enabled.
- `NavigationBarView` / `NavigationHandle`: alpha-hide only the gesture pill. The navigation bar root and gesture input remain active; the pill View is not made INVISIBLE.
- `FlexClockViewGroup`, `FlexClockTextView`, `DigitalClockTextView`: hide the Android 16 lockscreen clock/date views. `FlexClockViewGroup.setVisibility(int)` is hooked directly because this class overrides the base View method.
- `KeyguardIndicationArea` and `KeyguardIndicationTextView`: hide charging text, battery percentage/ETA and owner indication.
- `HeadsUpStatusBarView`, `ExpandableNotificationRow` and `NotificationStackScrollLayout`: hide Heads-up banners and the Keyguard notification list while Transparent Lock is active, including USB debugging and Download Manager notifications.
- `WirelessChargingView`: hide the wireless charging animation view.

The `PhoneStatusBarView`, `StatusBarWindowView` and `NavigationBarView` roots are not hidden. Quick Settings swipe-down, navigation gestures, swipe-up authentication and the original PIN/password/pattern bouncer are intentionally preserved. The navigation gesture pill is hidden visually by the same Hide Status & Navigation Indicators switch. Notification cards are hidden; Quick Settings remains available.

Application-rendered content is not altered. If a clock/date is part of the launcher or another app's own UI rather than the Android Keyguard, SystemUI cannot safely hide that app-owned widget without changing the background app itself.

## 3. Keep apps active when display is off

While Transparent Lock is enabled and Keyguard is showing:

- Existing `PowerManager` Binder query hooks report the display as interactive to application UIDs.
- `WindowManagerService.isKeyguardLocked()` and `isKeyguardShowingAndNotOccluded()` query results are masked for app UIDs; secure-state and credential APIs remain unchanged.
- `BroadcastQueueImpl.shouldSkipReceiver` is hooked with a signature check against the supplied Android 16 `services.jar`. It suppresses `ACTION_SCREEN_OFF`, `ACTION_SCREEN_ON` and `ACTION_USER_PRESENT` only for application UIDs. System UIDs continue receiving the broadcasts.
- SystemUI acquires a public-API `PARTIAL_WAKE_LOCK` when the physical display turns off and releases it when the display turns on, Keyguard is dismissed, or Transparent Lock is disabled.
- The existing Keyguard activity visibility and sleep-token behavior remains in place.

This is more effective than an `isInteractive()` query mask alone, but it cannot guarantee every app ignores display-state callbacks, `DisplayManager` listeners, DRM/codec policy, app-specific lifecycle logic or vendor power management. A partial wake lock also increases battery consumption while the display is off. It is released on screen-on, unlock, module disable or SystemUI process death.

No partial wake lock is acquired from inside `PowerManagerService`. No manual `goToSleep()` or `sleepDefaultDisplayFromPowerButton()` call is made by the Power hook.

## 4. Power behavior

- First short press with Take Over enabled calls `PhoneWindowManager.lockNow()` while the display is awake and Keyguard is not showing.
- When Keyguard is already showing, the hook delegates to the original Android `powerPress()` implementation.
- When the display is asleep, the hook also delegates to the native wake path.

## 5. Debug logging

The module writes logs with tag `TransparentLock` in `system_server` and `com.android.systemui`.

Control App: **Debug log → Load debug log → Copy log**.

ADB alternative:

```bash
adb logcat -c
# Reproduce the issue, then:
adb logcat -d -v threadtime -t 1000 TransparentLock:V '*:S'
```

Useful events include:

- `KEYGUARD_QUERY_MASK_INSTALLED`
- `SCREEN_BROADCAST_MASK_INSTALLED` / `SCREEN_STATE_BROADCAST_SUPPRESSED`
- `KEEPALIVE_INITIALIZED` / `KEEPALIVE_ACQUIRED` / `KEEPALIVE_RELEASED`
- `DIRECT_VIEW_HOOKS_INSTALLED`
- `DIRECT_TARGET_ROOT_FOUND` / `TARGET_VIEW_HIDDEN`
- `STATUS_BAR_ROOT_FOUND` / `STATUS_BAR_TREE`
- `POWER_PRESS`
- `KEYGUARD_ROOT_BOUND`
- `CONFIG_CHANGED`

The Control App reads a bounded logcat query for this tag only. It does not clear logs or upload them.

## 6. Build on Ubuntu 24.04 Docker

The container needs network access for the initial Android command-line tools and Gradle dependency downloads.

```bash
chmod +x setup-ubuntu.sh
./setup-ubuntu.sh
source /etc/profile.d/android-sdk.sh
java -version
sdkmanager --list_installed
```

Compile:

```bash
./gradlew --no-daemon clean \
  :app:assembleDebug \
  :app:testDebugUnitTest \
  :app:lintDebug
```

Debug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 7. Vector setup

1. Install the Control APK.
2. Open TransparentLock Control and grant root access for Settings.Global and logcat access.
3. Enable the module in Vector.
4. Confirm scopes `system` and `com.android.systemui` are enabled.
5. Reboot after updating module code.
6. After Android has fully booted, open the Control App. The master switch should be OFF.
7. Manually enable Transparent Lock; the setting-change broadcast and Settings.Global observer should apply it without toggling OFF/ON again.

## 8. Test sequence

1. Reboot and confirm Transparent Lock returns to OFF automatically.
2. Manually enable Transparent Lock and confirm it applies immediately without a second toggle.
3. Confirm Transparent Lock OFF restores normal Android lockscreen behavior.
4. Confirm the background app remains visible.
5. Confirm carrier, signal, battery, status icons, lockscreen clock/date, notifications and the navigation gesture pill disappear visually.
6. Confirm clock/date and charging estimate disappear.
7. Swipe down and confirm Quick Settings remains usable.
8. Press Power to lock, press again to turn the display off, then press again to wake it.
9. Test media/app continuation while the physical display is off.
10. Swipe up and confirm native PIN/password/pattern authentication.

If a target still appears, send the Control App Debug log. v0.4.4 records `BOOT_SESSION_RESET`, `CONFIG_OBSERVER_REGISTERED`, `CONFIG_BROADCAST_RECEIVED`, `CONFIG_SNAPSHOT`, `DECORATION_GATE`, `DECORATION_REFRESH`, `TARGET_VIEW_HIDDEN` and `NAV_HANDLE_VISUAL_HIDDEN`.

## 9. Known limitations

- The assistant has not built or tested this source on the user's tablet. Compile and device testing are still required.
- SystemUI class names/resource hierarchies can vary between GSI/vendor builds, although the target classes in the uploaded `SystemUI.apk` were checked.
- App behavior cannot be universally virtualized: apps may still observe display state through `DisplayManager`, lifecycle callbacks, DRM/codec policy or vendor extensions.
- Partial wake lock increases battery consumption while the screen is off.
- Keep-screen-on is a window-level best-effort control; it does not override adaptive-brightness sensor behavior.

## 10. Source layout

```text
TransparentLock/
├── app/src/main/java/uwu/chitoge/systemuimods/
│   ├── MainActivity.java
│   ├── TransparentLockModule.java
│   ├── SystemUiDecorationController.java
│   ├── SystemUiKeepAlive.java
│   ├── RuntimeConfig.java
│   ├── SettingsKeys.java
│   ├── BootSessionManager.java
│   ├── RootShell.java
│   ├── DeviceGuard.java
│   ├── RuntimeContext.java
│   └── Reflect.java
├── app/src/main/resources/META-INF/xposed/
├── docs/
├── artwork/
├── setup-ubuntu.sh
└── build.sh
```

