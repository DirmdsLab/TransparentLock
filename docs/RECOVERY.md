# Recovery after a Vector module boot loop

Version 0.3.0 caused a boot loop on the target tablet. Do not re-enable it.

## First: disable the framework/module so Android can boot

Vector is a Zygisk/Xposed framework and does not provide an independent boot-loop safe mode. Use the safe mode/recovery mechanism of the root manager (Magisk, KernelSU, or APatch). The Vector maintainer recommends entering the device's safe mode key combination; the exact timing/key sequence depends on the device and root manager.

After Android boots:

1. Open the Vector manager.
2. Disable `TransparentLock Control` (`uwu.chitoge.systemuimods`) from its module list/scope.
3. Reboot normally and confirm Android boots with TransparentLock disabled.
4. Only then install/build the 0.3.1 stability rollback source.

## Magisk-specific fallback

If ADB is available and root shell works, identify the installed Vector module directory first:

```sh
adb shell su -c 'ls -la /data/adb/modules | grep -i vector'
```

If the listed directory is exactly `/data/adb/modules/zygisk_vector`, Vector itself can be disabled for one boot by creating Magisk's `disable` marker:

```sh
adb shell su -c 'touch /data/adb/modules/zygisk_vector/disable'
adb reboot
```

This disables Vector framework injection (and therefore all LibXposed modules) until it is re-enabled in Magisk. Do not use this path if the actual directory name differs; inspect the directory first.

Last resort only: `magisk --remove-modules` removes **all** Magisk modules, not just TransparentLock or Vector. Use it only if you accept that other Magisk modules will also be removed.

## After recovery

Build and install 0.3.1 only after the device is booting normally. Keep TransparentLock disabled in Vector for the first boot after installing the APK. Confirm the APK installs, then enable the module and reboot only when ready to test. If the device becomes unstable again, disable the module from the root manager's recovery/safe mode rather than repeatedly rebooting with it enabled.
