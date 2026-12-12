# TransparentLock

- Android application ID: `uwu.chitoge.systemuimods` (same for debug and release builds).
- Launcher icon: the supplied Chitoge image, packaged as adaptive and legacy launcher icons.

Vector / LibXposed API 102 module plus a small control app. Version 0.2.1 fixes two LibXposed interceptor compile errors in `View.setVisibility(int)` and `ScrimView.setViewAlpha(float)`. Version 0.2.0 added lockscreen decoration suppression and runtime hook diagnostics. It does not patch, replace, or rebuild `services.jar` or `SystemUI.apk` on the device.

## Version 0.2.1 build fix

- LibXposed API 102 `Hooker.Chain.proceed` expects an `Object[]` argument array when forwarding replacement arguments. The two argument-bearing calls now use `chain.proceed(new Object[]{...})`.
- The source archive contains only `uwu/chitoge/systemuimods/` Java sources. If upgrading an extracted project, replace the old project directory rather than extracting over it; otherwise obsolete `id/asdadasd/transparentlock/` Java files from an earlier draft may remain and be compiled too.

## Control panel

The app contains exactly two switches:

1. **Transparent Lock**
   - OFF: the hooks pass through and Android uses its normal lockscreen behavior.
   - ON: the module asks ActivityTaskManager to keep activities visible while Keyguard is showing, removes the default-display Keyguard sleep token in the non-AOD lockscreen case, makes the background scrims transparent, and reports the display as interactive to ordinary application UIDs through the PowerManager Binder query.
   - The lockscreen's decorative content is hidden: large/small clock, date/weather/Smartspace, notification stack and icons, keyguard status row, lock/fingerprint indication, and bottom shortcuts. The Keyguard root and credential bouncer are not hidden.
   - Swipe gesture handling, navigation bar, and Quick Settings surfaces are deliberately left in place. The Quick Settings panel remains a separate surface; notification cards are hidden while Transparent Lock is active.

2. **Take Over Power Button** (available only while Transparent Lock is ON)
   - OFF: the short Power press keeps Android's normal behavior. The screen turns off; when it is woken, the transparent Keyguard is shown.
   - ON: the first short Power press while the display is awake and Keyguard is not showing requests `PhoneWindowManager.lockNow()` without running the normal sleep action. A second short press while Keyguard is already showing calls Android's native power-button sleep helper (or the PowerManager sleep API fallback). A Power press while the display is off falls through to Android's normal wake behavior.

Long-press, double-press, emergency gesture, and shutdown behavior are not deliberately replaced by this module.

## Important behavior and limits

This is a **best-effort framework modification**, not a guarantee that every app can be made unaware of physical display-off:

- `PowerManager.isInteractive()` and `isDisplayInteractive(0)` are reported as `true` to ordinary application UIDs while Transparent Lock is ON.
- Keyguard visibility and the Keyguard sleep-token path are changed so the foreground Activity has a better chance of remaining visible/running behind the lockscreen.
- The module does **not** suppress `ACTION_SCREEN_OFF` broadcasts, fake every `Display` API, bypass app-specific lifecycle decisions, or override DRM/video-app policies. An app that explicitly pauses on screen-off may still pause. The physical display being OFF is inherently observable by some APIs, broadcasts, sensors, codecs, and vendor services.
- With the panel physically off, no image can be seen on the panel. This module cannot promise that every video app continues rendering frames while the panel is off. Audio/background work depends on the app's own behavior and Android power policy.
- The module does not dismiss Keyguard, alter credentials, or bypass PIN/password/pattern authentication. The normal SystemUI bouncer remains responsible for authentication. Input is not intentionally redirected to the underlying app.
- If a required hook point is missing, the hook logs the failure and leaves that path on the original Android behavior. It is safer to lose the feature than to break Keyguard.

The source was prepared against the supplied Infinix X1101B device notes, lock/unlock dumps, the supplied `services.jar` / `SystemUI.apk` symbol strings, and the HotspotManager Vector project structure. The 0.2.0 SystemUI hooks target classes confirmed in the uploaded SystemUI DEX, including `KeyguardRootViewBinder`, `KeyguardClockViewBinder`, `SharedNotificationContainer`, `StatusBarStateControllerImpl`, and `ScrimView`. Runtime method lookup is reflective because Android framework internals are not public SDK APIs.

**No compile, boot, or device test has been performed here.** This is a source update for your next compile/test cycle, not a claim that the tablet-side bug is confirmed fixed. Build and test on the target tablet, with a recovery route available.

## Target profile

- Device identity guard: `X1101B` must appear in one of the device identity properties.
- GSI display/Lineage build identity is logged for diagnostics but is not a hard gate.
- Android API: 35 or newer.
- Framework scopes: `system` and `com.android.systemui`.
- Vector / LibXposed API: 102.
- SDK build target: Android SDK platform 36, Build Tools 36.0.0, JDK 17, Gradle 8.13, Android Gradle Plugin 8.13.2.

The uploaded fingerprint contains an Android 12 vendor fingerprint. The GSI build label supplied with it is `23.2-20260524-GAPPS-EROFS-GSI`; the module therefore uses the runtime SDK plus the X1101B device identity, rather than treating the vendor fingerprint's `:12/` segment as the active GSI API level. The `23.2` label is logged but is not a hard gate.

## 1. Place the source in the Docker container

From the Ubuntu 24.04 container, place and extract the ZIP wherever you want. Example:

```bash
mkdir -p /workspace
unzip /workspace/uwu.chitoge.systemuimods-source-v0.2.0.zip -d /workspace
cd /workspace/TransparentLock
```

If the ZIP is still on the Docker host, copy it first:

```bash
docker cp uwu.chitoge.systemuimods-source-v0.2.0.zip <container-name>:/workspace/uwu.chitoge.systemuimods-source-v0.2.0.zip
```

Then enter the container and extract it:

```bash
docker exec -it <container-name> bash
mkdir -p /workspace
unzip /workspace/uwu.chitoge.systemuimods-source-v0.2.0.zip -d /workspace
cd /workspace/TransparentLock
```

## 2. Install all build packages on Ubuntu 24.04

Run this inside the container. It starts with `apt-get update`, installs OpenJDK 17 and the required command-line utilities, downloads Google's Android command-line tools, accepts SDK licenses, and installs platform 36 / Build Tools 36.0.0 / platform-tools.

```bash
chmod +x setup-ubuntu.sh
./setup-ubuntu.sh
source /etc/profile.d/android-sdk.sh
```

The script installs the Android SDK under `/opt/android-sdk`. If you want another location, set `ANDROID_SDK_ROOT` before running it.

Check the environment:

```bash
java -version
printf 'JAVA_HOME=%s\n' "$JAVA_HOME"
printf 'ANDROID_SDK_ROOT=%s\n' "$ANDROID_SDK_ROOT"
sdkmanager --list_installed
```

Expected essentials:

- OpenJDK 17
- `platforms;android-36`
- `build-tools;36.0.0`
- `platform-tools`
- Gradle wrapper downloads Gradle 8.13 on first build

If the command-line tools archive URL has been superseded by Google, set `CMDLINE_TOOLS_REVISION` to the currently published Linux command-line-tools revision and rerun `setup-ubuntu.sh`.

## 3. Configure environment in every new shell

```bash
source /etc/profile.d/android-sdk.sh
cd /workspace/TransparentLock
```

The setup script also writes `/etc/profile.d/android-sdk.sh`, so source it whenever you open a fresh non-login shell.

## 4. Compile

```bash
chmod +x gradlew build.sh
./gradlew --version
./gradlew --no-daemon clean \
  :app:assembleDebug \
  :app:assembleRelease \
  :app:testDebugUnitTest \
  :app:lintRelease
```

Or run the same set with:

```bash
./build.sh
```

### APK output

Debug APK (signed with the Android debug key; recommended for first installation; package ID is `uwu.chitoge.systemuimods`):

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release APK:

- If no `keystore.properties` exists: `app/build/outputs/apk/release/app-release-unsigned.apk`
- If signing is configured: `app/build/outputs/apk/release/app-release.apk`

## 5. Optional release signing

Create a signing key inside the container:

```bash
mkdir -p signing
keytool -genkeypair -v \
  -keystore signing/transparentlock-release.jks \
  -alias transparentlock \
  -keyalg RSA -keysize 4096 -validity 10000
```

Create `keystore.properties` in the project root:

```properties
storeFile=signing/transparentlock-release.jks
storePassword=YOUR_STORE_PASSWORD
keyAlias=transparentlock
keyPassword=YOUR_KEY_PASSWORD
```

Then rebuild:

```bash
./gradlew --no-daemon :app:assembleRelease
```

Do not share the keystore or its passwords. Keep the same signing key for future in-place updates of the control app.

## 6. Install and enable in Vector

Use ADB from the host machine (or from the container if USB/ADB access has been passed through):

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If you installed an earlier draft whose package ID was `id.asdadasd.transparentlock` or `id.asdadasd.transparentlock.debug`, it is a different Android package and cannot be updated in place. Check installed IDs and remove the old draft once before installing this build:

```bash
adb shell pm list packages | grep -E 'id\.asdadasd\.transparentlock|uwu\.chitoge\.systemuimods'
adb uninstall id.asdadasd.transparentlock.debug  # if the earlier debug APK was installed
# or: adb uninstall id.asdadasd.transparentlock  # if the earlier release APK was installed
```

This project now uses `uwu.chitoge.systemuimods` for both debug and release variants. Future builds with the same signing key can be installed over it using `adb install -r`.

Then:

1. Open **TransparentLock Control**.
2. Grant the app root access in the Magisk prompt. The app uses root only to write its two `Settings.Global` switches.
3. Open Vector and enable the TransparentLock module.
4. Confirm these scopes are enabled: `system` and `com.android.systemui`.
5. Reboot once after the first install or any module code update so Vector loads the new hooks.
6. Open TransparentLock Control and turn ON **Transparent Lock**. Turn ON **Take Over Power Button** only if you want the first short Power press to show the transparent lockscreen without turning the display off.

The two switch values are stored in `Settings.Global`; changing either switch does not require rebuilding the APK or rebooting. The injected processes read the initial values and register a `ContentObserver` so switch changes are propagated at runtime.

## 7. Device test sequence

Keep ADB/recovery access available for the first test. Start with Transparent Lock OFF.

### A. Verify normal mode

1. Set both switches OFF.
2. Press Power.
3. Confirm the stock lockscreen appears and the stock authentication flow works.

### B. Transparent Lock ON, Power takeover OFF

1. Set Transparent Lock ON.
2. Keep Take Over Power Button OFF.
3. Open a video or animated app and start playback.
4. Press Power: the display should turn off using the normal power path.
5. Wake the display: the app should be visible behind the transparent lockscreen if the framework hooks are effective.
6. Try tapping the app behind the lockscreen; it must not receive touch input.
7. Swipe up and confirm the original PIN/password/pattern bouncer appears and unlocks normally.

### C. Transparent Lock ON, Power takeover ON

1. Set both switches ON.
2. Open an app.
3. Press Power once: Keyguard should appear while the display remains on.
4. Confirm the app is visible and does not receive touches.
5. Press Power again while still locked: the display should turn off.
6. Wake the display and verify the transparent lockscreen is shown.
7. Swipe up, authenticate, and verify normal unlock.

### D. Logs and diagnostics

```bash
adb logcat -c
adb logcat -s TransparentLock
```

Look for these messages:

- `MODULE_LOADED process=system` (system_server module actually loaded)
- `SYSTEM_SERVER_HOOKS_INSTALL_BEGIN` and `SYSTEM_SERVER_HOOKS_INSTALL_END`
- `Hook installed: KeyguardController.checkKeyguardVisibility`
- `Keyguard sleep-token hooks installed=...`
- `Hook installed: PhoneWindowManager.powerPress`
- `Hook installed: PowerManager BinderService.isInteractive`
- `StatusBarStateControllerImpl.setState hooks installed=...`
- `Lockscreen blanking hooks installed=...`
- `BlurUtils radius hooks installed=...`
- `Hook installed: ScrimView.setViewAlpha(background scrims only)`

If the screen is still not transparent or the lockscreen decorations remain visible, send the complete `adb logcat -d -s TransparentLock` output and these property values:

```bash
getprop ro.build.version.sdk
getprop ro.product.device
getprop ro.vendor.build.fingerprint
getprop ro.build.display.id
getprop ro.lineage.version
```

## 8. Emergency disable

If the display or lockscreen behaves incorrectly:

- If the control app is reachable, turn OFF Transparent Lock.
- If the control app is not reachable, use a root shell / recovery and run:

```bash
settings put global transparent_lock_enabled_v1 0
settings put global transparent_lock_power_takeover_v1 0
```

- You can also disable TransparentLock in Vector and reboot.

The module never edits the original `services.jar` or `SystemUI.apk`.
