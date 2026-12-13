# Changelog

## 0.4.0

- Power press while already locked now delegates to the original `PhoneWindowManager.powerPress()` implementation instead of manually invoking sleep APIs.
- Power presses while the display is already asleep delegate to the native wake path.
- Added Control App switches for status-bar indicator hiding, lockscreen timeout prevention and best-effort auto-dim prevention.
- Added SystemUI Keyguard-root `keepScreenOn` handling with restoration of the root's original flag.
- Added status-bar indicator matching for signal, Wi-Fi, battery, privacy and status notification icons while leaving the Quick Settings panel and swipe-down surface untouched.
- Added an in-app debug log reader and copy-to-clipboard action for the `TransparentLock` logcat tag.
- Added config, power, view-hide/restore and Keyguard-root diagnostics.
- Did not add partial wake locks or new PowerManagerService timeout/dim/sleep hooks.
