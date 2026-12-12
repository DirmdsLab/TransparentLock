# TransparentLock

- Android application ID: `uwu.chitoge.systemuimods` (same for debug and release builds).
- Launcher icon: supplied Chitoge image, packaged as adaptive and legacy launcher icons.
- Version: **0.3.0**.

Vector / LibXposed API 102 module plus a control app. It does not patch, replace, or rebuild `services.jar` or `SystemUI.apk` on the device.

## 0.3.0 changes

- Power takeover now delegates the second Power press to the native `PhoneWindowManager.powerPress()` path instead of reflectively invoking the sleep helper from inside the hook. The screen-off wake path is left native, with a stale `mPowerKeyHandled` reset on a Power press received while the screen is off.
- Adds a temporary partial CPU wake lock after a Power-button sleep while TransparentLock is active and Keyguard is showing. It is released on the default display wake and has a two-hour safety timeout. This is intended to reduce CPU suspend-related playback stutter; it cannot prevent app-specific `ACTION_SCREEN_OFF` handling or guarantee smooth video rendering with the physical display off.
- Adds **Disable Lockscreen Timeout** and **Disable Lockscreen Auto-Dim** controls. They apply only while TransparentLock is enabled and Keyguard is showing. Power-button screen-off remains available.
- Adds PowerManagerService hooks for the screen-off timeout and dim-duration calculations. A finite ten-year timeout is used to avoid arithmetic overflow in PowerManagerService scheduling.
- Adds direct Android 16 SystemUI binder hooks for FlexClock views, SharedNotificationContainer, KeyguardIndicationArea, and battery indication refreshes.
- Expands lockscreen view targets to hide clock, notification stack/icons, charging estimate / battery-full ETA, and indication text. The Quick Settings panel, swipe-to-bouncer path, navigation bar, and native credential bouncer are not targeted.

## Control panel

The app contains four switches:

1. **Transparent Lock**
   - OFF: hooks pass through; Android uses its normal lockscreen behavior.
   - ON: asks ActivityTaskManager to keep the foreground Activity visible while Keyguard is showing, removes the default-display Keyguard sleep token in the non-AOD lockscreen case, makes background scrims transparent, and reports the display as interactive to ordinary application UIDs through PowerManager Binder queries.
   - Hides lockscreen clock/date/Smartspace, notification stack/icons, Keyguard status row, indication area (including charging estimate), and bottom shortcuts. The Keyguard root and credential bouncer are not hidden.
   - Swipe gesture, navigation bar, and Quick Settings surfaces are deliberately left in place.

2. **Take Over Power Button** (available only while Transparent Lock is ON)
   - OFF: short Power press follows Android's normal behavior.
   - ON: first short press while unlocked requests `PhoneWindowManager.lockNow()` without explicitly sleeping the display. A later short press while Keyguard is showing is delegated to Android's native `powerPress()` behavior, which normally turns the display off. A Power press received while the display is off is delegated to Android's native wake path.
   - Long-press, double-press, emergency gesture, and shutdown behavior are not deliberately replaced.

3. **Disable Lockscreen Timeout** (available only while Transparent Lock is ON)
   - ON: prevents inactivity timeout from turning off the display while Keyguard is showing. Pressing Power still turns the display off.
   - OFF: the normal Android screen-off timeout is used.

4. **Disable Lockscreen Auto-Dim** (available only while Transparent Lock is ON)
   - ON: disables the inactivity dim phase while Keyguard is showing.
   - OFF: the normal Android dim behavior is used.
   - This does not disable ambient-light-sensor / adaptive brightness changes.

The two new timeout settings default to ON for an existing installation. All four values are stored in `Settings.Global`; changing a switch does not require rebuilding the APK or rebooting. Injected processes register a `ContentObserver` to refresh settings.

## Important behavior and limits

This is a **best-effort framework modification**, not a guarantee that every app can be made unaware of physical display-off:

- `PowerManager.isInteractive()` and `isDisplayInteractive(0)` are reported as `true` to ordinary application UIDs while Transparent Lock is ON.
- Keyguard visibility and the Keyguard sleep-token path are changed so the foreground Activity has a better chance of remaining visible/running behind the lockscreen.
- The temporary partial CPU wake lock helps prevent CPU suspend after a Power-button screen-off. It can increase battery use while the display is off and is released on wake or after two hours.
- The module does **not** suppress `ACTION_SCREEN_OFF` broadcasts, fake every `Display` API, bypass app-specific lifecycle decisions, or override DRM/video-app policies. An app that explicitly pauses on screen-off may still pause or stutter.
- With the panel physically off, Android/vendor display and codec paths may stop or throttle rendering. The module cannot guarantee every video app continues rendering frames smoothly while the panel is off.
- The lockscreen timeout hook uses a long finite timeout while Keyguard is showing. Device-admin / vendor-specific power policies may still behave differently on some builds.
- The module does not dismiss Keyguard, alter credentials, or bypass PIN/password/pattern authentication. The normal SystemUI bouncer remains responsible for authentication. Input is not intentionally redirected to the underlying app.
- If a required hook point is missing, the hook logs the failure and leaves that path on original Android behavior. It is safer to lose the feature than to break Keyguard.

The source was prepared against the supplied Infinix X1101B device notes, lock/unlock dumps, supplied `services.jar` / `SystemUI.apk` symbol strings, and the HotspotManager Vector project structure. Runtime method lookup is reflective because Android framework internals are not public SDK APIs.

**No compile, boot, or device test has been performed for 0.3.0 here.** This is a source update for your next compile/test cycle, not a claim that the tablet-side bugs are confirmed fixed.

## Target profile

- Device identity guard: `X1101B` must appear in one of the device identity properties.
- GSI display/Lineage build identity is logged for diagnostics but is not a hard gate.
- Android API: 35 or newer.
- Framework scopes: `system` and `com.android.systemui`.
- Vector / LibXposed API: 102.
- SDK build target: Android SDK platform 36, Build Tools 36.0.0, JDK 17, Gradle 8.13, Android Gradle Plugin 8.13.2.

The uploaded fingerprint contains an Android 12 vendor fingerprint. The GSI build label supplied with it is `23.2-20260524-GAPPS-EROFS-GSI`; the module uses runtime SDK plus X1101B device identity, rather than treating the vendor fingerprint's `:12/` segment as the active GSI API level. The `23.2` label is logged but is not a hard gate.

## 1. Place the source in the Docker container

Extract the ZIP into `/workspace`:

```bash
mkdir -p /workspace
unzip /workspace/uwu.chitoge.systemuimods-source-v0.3.0.zip -d /workspace
cd /workspace/TransparentLock
```

For an update, replace the previous source directory instead of extracting over it, so obsolete `.java` files are not left behind.

## 2. Install packages on Ubuntu 24.04

```bash
chmod +x setup-ubuntu.sh
./setup-ubuntu.sh
source /etc/profile.d/android-sdk.sh
```

The script starts with `apt-get update`, installs OpenJDK 17 and build utilities, downloads Google's Android command-line tools, accepts SDK licenses, and installs Android platform 36 / Build Tools 36.0.0 / platform-tools.

Check:

```bash
java -version
printf 'JAVA_HOME=%s\n' "$JAVA_HOME"
printf 'ANDROID_SDK_ROOT=%s\n' "$ANDROID_SDK_ROOT"
sdkmanager --list_installed
```

## 3. Configure environment in every new shell

```bash
source /etc/profile.d/android-sdk.sh
cd /workspace/TransparentLock
```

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

Or:

```bash
./build.sh
```

### APK output

Debug APK:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Release APK:

- Without `keystore.properties`: `app/build/outputs/apk/release/app-release-unsigned.apk`
- With release signing configured: `app/build/outputs/apk/release/app-release.apk`

## 5. Optional release signing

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

Keep the same signing key for future in-place updates. Do not share the keystore or its passwords.

## 6. Install and enable in Vector

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then:

1. Open **TransparentLock Control** and grant root access in the Magisk prompt.
2. Open Vector and enable the module.
3. Confirm scopes `system` and `com.android.systemui` are enabled.
4. Reboot after the first install or any module code update so Vector loads the new hooks.
5. Open TransparentLock Control and enable **Transparent Lock**. Enable the other switches as desired.

The control app uses root only to read/write its `Settings.Global` values.

## 7. Device test sequence

Keep ADB/recovery access available for the first test. Start with Transparent Lock OFF.

### A. Normal mode

1. Turn Transparent Lock OFF.
2. Press Power and verify the stock lockscreen and stock authentication.

### B. Transparent Lock with Power takeover OFF

1. Turn Transparent Lock ON and Power takeover OFF.
2. Start media playback in a foreground app.
3. Press Power: the display should turn off normally.
4. Wake the display: the app should be visible behind the transparent lockscreen.
5. Confirm touch does not reach the underlying app.
6. Swipe up and verify the native PIN/password/pattern bouncer.

### C. Transparent Lock with Power takeover ON

1. Turn Transparent Lock ON and Power takeover ON.
2. Open an app and start media playback.
3. Press Power once: Keyguard should appear while the display stays on.
4. Press Power again while locked: the display should turn off through Android's native path.
5. Press Power again: the display must wake and show Transparent Lock.
6. Verify media continuity, touch blocking, swipe, and authentication.

### D. Timeout and auto-dim

1. With Transparent Lock ON, enable both **Disable Lockscreen Timeout** and **Disable Lockscreen Auto-Dim**.
2. Lock without pressing Power again and wait longer than the normal screen timeout. The display should remain on and should not inactivity-dim.
3. Press Power to turn the display off manually. Wake it and verify the transparent lockscreen returns.
4. Turn either option OFF and verify that option returns to normal Android behavior.

### E. Empty lockscreen

Verify that clock/date, notification cards/icons, charging estimate / battery-full ETA, and indication text are hidden. Quick Settings, navigation bar, swipe, and the credential bouncer should remain usable.

### F. Logs

```bash
adb logcat -c
adb logcat -s TransparentLock
```

Look for:

- `SYSTEM_SERVER_HOOKS_INSTALL_BEGIN` / `SYSTEM_SERVER_HOOKS_INSTALL_END`
- `KeyguardController.setKeyguardShown hooks installed=...`
- `Hook installed: PowerManagerService.getScreenOffTimeoutLocked`
- `Hook installed: PowerManagerService.getScreenDimDurationLocked`
- `Hook installed: PowerManagerService.goToSleepInternal (CPU continuity)`
- `Hook installed: PhoneWindowManager.interceptPowerKeyDown wake recovery`
- `Power takeover: locked short press delegated to native powerPress`
- `CPU continuity partial wake lock acquired`
- `KeyguardStateController setShowing hooks installed=...`
- `SystemUI binder-specific hooks installed=...`

If a bug remains, send the complete output of:

```bash
adb logcat -d -s TransparentLock
```

Also send these properties:

```bash
getprop ro.build.version.sdk
getprop ro.product.device
getprop ro.vendor.build.fingerprint
getprop ro.build.display.id
getprop ro.lineage.version
```

## 8. Emergency disable

If the control app is reachable, turn Transparent Lock OFF. Otherwise use a root shell / recovery:

```bash
settings put global transparent_lock_enabled_v1 0
settings put global transparent_lock_power_takeover_v1 0
```

Then disable TransparentLock in Vector and reboot if required. The module never edits the original `services.jar` or `SystemUI.apk`.
