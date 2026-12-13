# TransparentLock v0.4.0

Android 16 / Vector / LibXposed API 102 module for Infinix X1101B. The project builds one Control APK and hooks `system_server` plus `com.android.systemui`. It does not patch `services.jar` or `SystemUI.apk`.

- Application ID: `uwu.chitoge.systemuimods`
- Version: `0.4.0` (versionCode 6)
- Target device guard: X1101B, Android API 35 or newer
- Module entrypoint: `uwu.chitoge.systemuimods.TransparentLockModule`
- Vector scopes: `system`, `com.android.systemui`

## 1. What is included

### Control settings

| Setting | Default | Behavior |
|---|---:|---|
| Transparent Lock | OFF | Master switch. OFF leaves Android's normal lockscreen behavior. |
| Take Over Power Button | OFF | First short press while unlocked requests Keyguard without sleeping the display. A later press while locked delegates to the original Android `powerPress` implementation. |
| Hide Status Bar Indicators | ON | Hides status-bar icons/indicators (clock, signal, Wi-Fi, battery, privacy/status icons) while Transparent Lock is visible. Does not hide the Quick Settings panel or its swipe-down gesture. |
| Disable Lockscreen Timeout | OFF | Applies `View.setKeepScreenOn(true)` to the Keyguard root while the transparent lockscreen is visible. |
| Disable Lockscreen Auto-Dim | OFF | Uses the same window-level keep-awake behavior as the timeout setting. Android does not expose a safe independent per-window switch for idle dim on this target; enabling either keep-awake setting can prevent both idle dim and screen timeout. |

Power behavior in v0.4.0 is intentionally conservative:

- The first short press with Take Over enabled calls `PhoneWindowManager.lockNow()`.
- When Keyguard is already showing, the hook calls `chain.proceed()` so Android executes its native Power-button sleep path.
- When the display is already asleep, the hook also delegates to the native path so the normal wake behavior is retained.
- The module does not create a partial wake lock and does not add new PowerManagerService timeout/dim hooks.

### Transparent lockscreen appearance

When Transparent Lock is active and Keyguard is showing, the module hides known lockscreen decoration views:

- Clock/date/Smartspace
- Notification stack and status notification icons
- Keyguard status bar indicators (when Hide Status Bar Indicators is ON)
- Carrier/signal/Wi-Fi/battery/privacy/status icons
- Keyguard indication text and bottom shortcuts

The module deliberately does not target:

- Keyguard root / gesture handlers
- PIN, password, or pattern bouncer
- Navigation bar
- Quick Settings panel and QS tiles

The Quick Settings panel remains accessible by swiping down. Notification cards remain hidden while Transparent Lock is active.

## 2. Debug logging

The module writes log messages under the `TransparentLock` tag in `system_server` and `com.android.systemui`.

The Control App includes a **Debug log** panel:

1. Reproduce the issue on the tablet.
2. Open TransparentLock Control.
3. Tap **Load debug log**.
4. Tap **Copy log** and send the copied text with the bug description.

ADB alternative:

```bash
adb logcat -c
# Reproduce the issue, then:
adb logcat -d -v threadtime -t 350 TransparentLock:V '*:S'
```

Useful events include:

- `MODULE_LOADED`
- `SYSTEM_SERVER_STARTING`
- `SYSTEM_SERVER_HOOKS_INSTALL_BEGIN/END`
- `SYSTEMUI_PACKAGE_LOADED`
- `POWER_PRESS`
- `CONFIG_CHANGED`
- `STATUS_BAR_STATE`
- `KEYGUARD_SHOWING`
- `DECORATION_HIDDEN` / `DECORATION_RESTORED`
- `KEYGUARD_ROOT_BOUND`
- `KEEP_SCREEN_ON_UPDATE_FAILED`

The Control App log reader uses root to run a bounded `logcat` query for this tag only. It does not clear logs or upload them anywhere.

## 3. Build on Ubuntu 24.04 Docker

The container needs network access for the initial Android command-line tools and Gradle dependency downloads.

### Install packages and Android SDK

From the extracted project root:

```bash
chmod +x setup-ubuntu.sh
./setup-ubuntu.sh
```

The script runs `apt-get update`, installs OpenJDK 17 and required command-line packages, downloads Android command-line tools, installs Android SDK Platform 36 and Build Tools 36.0.0, and accepts SDK licenses.

### Export environment

```bash
source /etc/profile.d/android-sdk.sh

java -version
printf 'JAVA_HOME=%s\n' "$JAVA_HOME"
printf 'ANDROID_SDK_ROOT=%s\n' "$ANDROID_SDK_ROOT"
sdkmanager --list_installed
```

### Compile

Debug APK plus unit tests and lint:

```bash
./gradlew --no-daemon clean \
  :app:assembleDebug \
  :app:testDebugUnitTest \
  :app:lintDebug
```

Or build all configured variants/checks:

```bash
./build.sh
```

Debug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release APK:

```text
app/build/outputs/apk/release/app-release.apk
```

### Install

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The package ID remains `uwu.chitoge.systemuimods`, so an APK signed with the same key can update the existing installation. Debug and release signing keys are not interchangeable unless configured consistently.

## 4. Vector setup

1. Install the Control APK.
2. Open TransparentLock Control and grant root access when requested. Root is used to read/write the module's `Settings.Global` values and read its own logcat tag.
3. Enable the module in Vector.
4. Confirm the scopes `system` and `com.android.systemui` are enabled.
5. Reboot after installing/updating module code so Vector loads the new hooks.
6. Open Control App and enable Transparent Lock.

Settings are written to `Settings.Global` and observed at runtime. Changing a setting does not require rebuilding the APK or rebooting.

## 5. Suggested test sequence

1. Set Transparent Lock OFF and confirm the stock lockscreen behaves normally.
2. Enable Transparent Lock, leave Power takeover OFF, lock and wake the screen. Confirm the app remains visible behind the lockscreen and touch input is blocked.
3. Enable Hide Status Bar Indicators. Confirm signal, Wi-Fi, battery and status icons disappear while swipe-down Quick Settings remains accessible.
4. Enable Power takeover. Press Power once while unlocked: Keyguard should appear with the display still on.
5. Press Power while Keyguard is showing: the native Android Power path should turn the display off.
6. Press Power again while the display is off: the native Android wake path should wake the display.
7. Test timeout/auto-dim settings separately. Power should still be able to turn the display off.
8. Swipe up and confirm the original PIN/password/pattern authentication works.

After each failure, load and copy the Debug log from the Control App.

## 6. Known limitations

- The module cannot guarantee that every app ignores physical display-off broadcasts, lifecycle callbacks, DRM/codec policies, or vendor-specific power management.
- The interactive-query hooks mask selected PowerManager queries for ordinary application UIDs, but they do not suppress all screen-off signals.
- `View.setKeepScreenOn(true)` is a window-level keep-awake mechanism. It is not an independent control for Android's separate internal dim and timeout calculations; the two UI settings are best-effort controls and may overlap.
- SystemUI resource IDs and class names can vary between GSI/vendor builds. The debug log records which hooks install and which views are hidden.
- This source revision has not been built or tested on the user's tablet by the assistant. Compile and device testing remain required.

## 7. Source layout

```text
TransparentLock/
├── app/src/main/java/uwu/chitoge/systemuimods/
│   ├── MainActivity.java
│   ├── TransparentLockModule.java
│   ├── SystemUiDecorationController.java
│   ├── RuntimeConfig.java
│   ├── SettingsKeys.java
│   ├── RootShell.java
│   ├── DeviceGuard.java
│   ├── RuntimeContext.java
│   └── Reflect.java
├── app/src/main/resources/META-INF/xposed/
├── docs/
├── artwork/
├── setup-ubuntu.sh
├── build.sh
└── README.md
```
