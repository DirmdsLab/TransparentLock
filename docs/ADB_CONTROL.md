# TransparentLock ADB control

TransparentLock v0.4.8 can be enabled or disabled without opening the Control App. The helper uses the same `Settings.Global` keys and SystemUI refresh broadcast as the Control App.

Run these commands on the computer that has the tablet connected and authorized with ADB. They do not need root on the computer; Android's `adb shell settings` command writes the Global settings.

## Helper script (Ubuntu/Linux/macOS)

From the project directory:

```bash
chmod +x adb/transparentlock.sh
./adb/transparentlock.sh on
./adb/transparentlock.sh off
./adb/transparentlock.sh status
```

The `on` command refuses to run until Android reports `sys.boot_completed=1`. It writes the current boot count to `transparent_lock_last_boot_count_v1`, sets `transparent_lock_enabled_v1=1`, verifies both values, and sends the module's existing targeted refresh broadcast to SystemUI.

The `off` command writes `transparent_lock_enabled_v1=0` and sends the refresh broadcast. `status` prints both the stored setting and effective state.

## Direct ADB commands

Enable for the current boot:

```bash
adb shell 'boot_count=$(settings get global boot_count); [ -n "$boot_count" ] && [ "$boot_count" != "null" ] || boot_count=$(getprop sys.boot_count); [ "$(getprop sys.boot_completed)" = "1" ] || { echo "Wait for boot completion"; exit 1; }; settings put global transparent_lock_last_boot_count_v1 "$boot_count" && settings put global transparent_lock_enabled_v1 1 && am broadcast --user 0 -a uwu.chitoge.systemuimods.action.CONFIG_CHANGED -p com.android.systemui'
```

Disable immediately:

```bash
adb shell 'settings put global transparent_lock_enabled_v1 0 && am broadcast --user 0 -a uwu.chitoge.systemuimods.action.CONFIG_CHANGED -p com.android.systemui'
```

Check effective state:

```bash
adb shell 'echo boot_completed=$(getprop sys.boot_completed); echo boot_count=$(settings get global boot_count); echo boot_marker=$(settings get global transparent_lock_last_boot_count_v1); echo stored_enabled=$(settings get global transparent_lock_enabled_v1)'
```

## Behavior across reboot

The master switch remains a per-boot opt-in. The module's boot-session logic resets it to OFF on the next boot. Run the `on` command again after Android has fully booted if you want to enable it for that session. Other preferences (Power takeover, hide indicators, timeout, auto-dim) are not changed by these commands.

## Troubleshooting

- Check connection with `adb devices` and authorize the computer on the tablet.
- If the helper reports boot is incomplete, wait for the tablet to finish starting and retry.
- If the stored setting is `1` but effective state is `OFF`, compare `boot_count` and `boot_marker`; the helper's `on` command updates the marker for the current boot.
- If settings show the expected values but SystemUI does not refresh, verify the Vector module is enabled for both `system` and `com.android.systemui`, then inspect `adb logcat -d -s TransparentLock`.
- These commands control the master Transparent Lock toggle only. They do not change the secondary feature preferences.
