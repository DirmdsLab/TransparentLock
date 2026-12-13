#!/usr/bin/env sh
# TransparentLock ADB master-toggle helper.
# Run this on the computer that has adb connected to the Android device.
set -eu

PACKAGE='com.android.systemui'
CONFIG_ACTION='uwu.chitoge.systemuimods.action.CONFIG_CHANGED'
ENABLED_KEY='transparent_lock_enabled_v1'
BOOT_MARKER_KEY='transparent_lock_last_boot_count_v1'

usage() {
  cat <<'USAGE'
Usage:
  ./adb/transparentlock.sh on      Enable TransparentLock for this boot
  ./adb/transparentlock.sh off     Disable TransparentLock immediately
  ./adb/transparentlock.sh status  Show stored and effective state
USAGE
}

if ! command -v adb >/dev/null 2>&1; then
  echo 'ERROR: adb was not found. Install Android platform-tools and add adb to PATH.' >&2
  exit 127
fi

if ! adb get-state >/dev/null 2>&1; then
  echo 'ERROR: no authorized ADB device. Check USB debugging and run: adb devices' >&2
  exit 1
fi

read_global() {
  adb shell settings get global "$1" 2>/dev/null | tr -d '\r'
}
read_prop() {
  adb shell getprop "$1" 2>/dev/null | tr -d '\r'
}

send_refresh() {
  adb shell am broadcast --user 0 -a "$CONFIG_ACTION" -p "$PACKAGE"
}

get_boot_count() {
  value="$(read_global boot_count)"
  if [ -z "$value" ] || [ "$value" = 'null' ] || [ "$value" = '-1' ]; then
    value="$(read_prop sys.boot_count)"
  fi
  printf '%s' "$value"
}

command_name="${1:-}"
case "$command_name" in
  on)
    boot_completed="$(read_prop sys.boot_completed)"
    if [ "$boot_completed" != '1' ]; then
      echo 'ERROR: Android has not completed boot yet. Wait until the home screen is ready, then retry.' >&2
      exit 1
    fi

    boot_count="$(get_boot_count)"
    if [ -z "$boot_count" ] || [ "$boot_count" = 'null' ] || [ "$boot_count" = '-1' ]; then
      echo 'ERROR: could not read the current Android boot_count.' >&2
      exit 1
    fi

    # Mark this boot as explicitly opted-in, then set the existing master key.
    # This is required because RuntimeConfig gates ENABLED against the boot marker.
    adb shell settings put global "$BOOT_MARKER_KEY" "$boot_count"
    adb shell settings put global "$ENABLED_KEY" 1

    actual_marker="$(read_global "$BOOT_MARKER_KEY")"
    actual_enabled="$(read_global "$ENABLED_KEY")"
    if [ "$actual_marker" != "$boot_count" ] || [ "$actual_enabled" != '1' ]; then
      echo "ERROR: settings write was not confirmed (marker=$actual_marker enabled=$actual_enabled)." >&2
      exit 1
    fi

    send_refresh
    echo 'TransparentLock ON requested for this boot.'
    echo 'Check effective state with: ./adb/transparentlock.sh status'
    ;;

  off)
    adb shell settings put global "$ENABLED_KEY" 0
    actual_enabled="$(read_global "$ENABLED_KEY")"
    if [ "$actual_enabled" != '0' ]; then
      echo "ERROR: could not confirm OFF (enabled=$actual_enabled)." >&2
      exit 1
    fi
    send_refresh
    echo 'TransparentLock OFF requested.'
    ;;

  status)
    boot_completed="$(read_prop sys.boot_completed)"
    boot_count="$(get_boot_count)"
    marker="$(read_global "$BOOT_MARKER_KEY")"
    stored_enabled="$(read_global "$ENABLED_KEY")"
    effective='OFF'
    if [ "$boot_completed" = '1' ] \
      && [ -n "$boot_count" ] \
      && [ "$boot_count" != 'null' ] \
      && [ "$boot_count" = "$marker" ] \
      && [ "$stored_enabled" = '1' ]; then
      effective='ON'
    fi
    printf 'boot_completed=%s\nboot_count=%s\nboot_marker=%s\nstored_enabled=%s\neffective_state=%s\n' \
      "$boot_completed" "$boot_count" "$marker" "$stored_enabled" "$effective"
    ;;

  *)
    usage
    exit 2
    ;;
esac
