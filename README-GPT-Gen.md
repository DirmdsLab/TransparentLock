# TransparentLock v0.4.8

Android 16 / Vector / LibXposed API 102 module for Infinix X1101B. The project builds one Control APK and hooks `system_server` plus `com.android.systemui`. It does not patch `services.jar` or `SystemUI.apk`.

- Application ID: `uwu.chitoge.systemuimods`
- Version: `0.4.8` (versionCode 14)
- Target device guard: X1101B, Android API 35 or newer
- Module entrypoint: `uwu.chitoge.systemuimods.TransparentLockModule`
- Vector scopes: `system`, `com.android.systemui`

## 1. Control settings

| Setting | Default | Behavior |
|---|---:|---|
| Transparent Lock | OFF after every reboot | Per-boot master switch. It is cleared on each new boot and must be manually turned ON after startup. OFF leaves Android's normal lockscreen behavior. |
| Take Over Power Button | OFF | First short press while unlocked requests Keyguard without sleeping the display. A later press while locked delegates to native Android `powerPress`. |
| Hide Top Status Bar Icons | ON | Hides the top carrier/status row and lockscreen date while Transparent Lock is active. The bottom white home/gesture indicator is untouched. |
| Disable Lockscreen Timeout | ON (new install) | Applies `View.setKeepScreenOn(true)` to the Keyguard root and StatusBarWindowView while Transparent Lock is visible. |
| Disable Lockscreen Auto-Dim | ON (new install) | Uses the same window-level keep-awake behavior. Android does not expose a safe independent per-window switch for idle dim on this target; these controls can overlap. |

## 2. Visual behavior

The target SystemUI classes were confirmed in the supplied `SystemUI.apk`. v0.4.6 uses concrete view roots, lifecycle rescans and an explicit settings-change signal instead of relying only on a one-time visibility pass:

- `PhoneStatusBarView`: hide the `status_bar_contents` visual container and its visual descendants while preserving the `PhoneStatusBarView` root and swipe-down handler.
- `KeyguardStatusBarView`: hide the complete `keyguard_header` carrier/status-indicator header when Hide Top Status Bar Icons is enabled; reapply after `updateVisibilities()` and controller `updateViewState()`.
- `VariableDateView` / `VariableDateViewController`: hide the lockscreen date view on attach and measure, using the exact class found in the supplied SystemUI DEX.
- `FlexClockViewGroup`, `FlexClockTextView`, `DigitalClockTextView`: hide the Android 16 lockscreen clock. `VariableDateView` and `VariableDateViewController` are handled as the separate lockscreen date view. `FlexClockViewGroup.setVisibility(int)` is hooked directly because this class overrides the base View method.
- `KeyguardIndicationArea` and `KeyguardIndicationTextView`: hide charging text, battery percentage/ETA and owner indication.
- `HeadsUpStatusBarView`, `ExpandableNotificationRow` and `NotificationStackScrollLayout`: hide Heads-up banners and the Keyguard notification list while Transparent Lock is active, including USB debugging and Download Manager notifications.
- `WirelessChargingView`: hide the wireless charging animation view.

The `PhoneStatusBarView` and `StatusBarWindowView` roots are not hidden. Quick Settings swipe-down and swipe-up authentication are intentionally preserved. The bottom white home/gesture indicator is not hooked, alpha-masked or hidden. Notification cards are hidden; Quick Settings remains available.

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
5. Turn ON Hide Top Status Bar Icons and confirm the top carrier/signal/battery row and lockscreen date disappear. Confirm the bottom white home/gesture indicator remains unchanged.
6. Confirm the lockscreen date and charging estimate disappear.
7. Swipe down and confirm Quick Settings remains usable.
8. Press Power to lock, press again to turn the display off, then press again to wake it.
9. Test media/app continuation while the physical display is off.
10. Swipe up and confirm native PIN/password/pattern authentication.

If a target still appears, send the Control App Debug log. v0.4.6 records `BOOT_SESSION_RESET`, `CONFIG_OBSERVER_REGISTERED`, `CONFIG_BROADCAST_RECEIVED`, `CONFIG_SNAPSHOT`, `DECORATION_GATE`, `DECORATION_REFRESH`, `TARGET_VIEW_HIDDEN`, `DIRECT_TARGET_VIEW`, `KEYGUARD_STATUS_BAR_REFRESH` and `CONTROLLER_REFRESH_HOOK_INSTALLED`.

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



## v0.4.6 scope

This revision returns to the v0.4.4 implementation and limits new behavior to the top status-bar visuals and lockscreen date. The bottom white home/gesture indicator is intentionally untouched. It does not include the broad alpha pass from v0.4.5. Enable `Hide Top Status Bar Icons` together with Transparent Lock. Quick Settings swipe-down remains handled by the original PhoneStatusBarView root.


## v0.4.7 visual fix details

The top status bar is hidden at the draw stage only for `PhoneStatusBarView`, `KeyguardStatusBarView`, and the lockscreen `FlexClockViewGroup`, while their root/touch handlers remain active. The date target is handled by the existing view lifecycle/visibility hooks plus `TextView.setText` update hooks, so the controller hides the date after SystemUI populates or refreshes it. The lockscreen `FlexClockViewGroup` is also targeted at its own draw stage. No per-frame global TextView draw hook is installed.


## Quick Settings toggle (v0.4.8)

The app now registers a native Android Quick Settings tile named **Transparent Lock**. It toggles the same master setting as the Control App and the ADB helper; it does not create a separate feature state.

### Add the tile

1. Build and install the updated APK.
2. Open the Android Quick Settings shade and enter **Edit** (pencil button).
3. Find **Transparent Lock** in the available tiles and drag/add it to the active tile area.
4. Tap the tile to switch Transparent Lock ON or OFF. Active means ON; inactive means OFF.

The tile reads the current setting when Quick Settings starts listening and observes changes to the master setting while the panel is open. It uses the app's existing root-shell permission to write the same `Settings.Global` key and sends the existing SystemUI configuration broadcast. Grant root to TransparentLock Control once in Magisk/KernelSU before using the tile. If root is unavailable, the tile reports that the Control App must be opened to grant root.

The master switch remains a per-boot opt-in. It is OFF after reboot and must be enabled manually through the app, the Quick Settings tile, or the ADB helper after Android finishes booting. Power takeover and appearance preferences are not changed by the tile.

### ADB helper

The source ZIP also includes `adb/transparentlock.sh` for computer-side control. See [docs/ADB_CONTROL.md](docs/ADB_CONTROL.md).

