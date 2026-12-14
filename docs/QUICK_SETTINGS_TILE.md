# TransparentLock Quick Settings tile

## Install

1. Build and install the v0.4.8 APK.
2. Grant root access to TransparentLock Control in Magisk/KernelSU.
3. Open Quick Settings and tap Edit (pencil).
4. Add **Transparent Lock** to the active tiles.

## Use

- Tile active: Transparent Lock ON.
- Tile inactive: Transparent Lock OFF; Android uses the normal lockscreen.
- The tile reads the master state when Quick Settings starts listening and watches the master Settings.Global key while the shade is open.
- The tile writes the same master key used by the Control App and `adb/transparentlock.sh`. It does not alter Power takeover or appearance preferences.
- After reboot the master state is OFF. Tap the tile after boot to opt in for that boot session.

## Root access

The tile uses the app's existing `su` helper because ordinary apps cannot write this protected Global setting. Grant root to TransparentLock Control once. If root is not granted, the tile becomes unavailable and asks you to open the Control App to grant root.

## Logs

Filter logs with:

```sh
adb logcat -s TransparentLock
```

Relevant tags include `QS_TILE_STATE`, `QS_TILE_TOGGLE_SUCCESS`, `QS_TILE_TOGGLE_FAILED`, and `QS_TILE_UPDATE_FAILED`.
