package uwu.chitoge.systemuimods;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

final class RootShell {
    static final class Result {
        final int exitCode;
        final String output;

        Result(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output == null ? "" : output;
        }

        boolean isSuccess() { return exitCode == 0; }
    }

    static final class SettingsSnapshot {
        final boolean root;
        final boolean enabled;
        final boolean powerTakeover;
        final boolean hideStatusIcons;
        final boolean disableLockscreenTimeout;
        final boolean disableLockscreenAutoDim;
        final String error;

        SettingsSnapshot(boolean root, boolean enabled, boolean powerTakeover,
                         boolean hideStatusIcons, boolean disableLockscreenTimeout,
                         boolean disableLockscreenAutoDim, String error) {
            this.root = root;
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
            this.hideStatusIcons = hideStatusIcons;
            this.disableLockscreenTimeout = disableLockscreenTimeout;
            this.disableLockscreenAutoDim = disableLockscreenAutoDim;
            this.error = error == null ? "" : error;
        }
    }

    static SettingsSnapshot readSettings() {
        String command = "echo __TL_UID__; id -u; "
                + "boot_count=$(settings get global boot_count 2>/dev/null); "
                + "if [ -z \"$boot_count\" ] || [ \"$boot_count\" = \"null\" ]; then boot_count=$(getprop sys.boot_count); fi; "
                + "last_boot=$(settings get global " + SettingsKeys.LAST_BOOT_COUNT + " 2>/dev/null); "
                + "boot_completed=$(getprop sys.boot_completed); "
                + "if [ \"$boot_completed\" = \"1\" ] && [ -n \"$boot_count\" ] && [ \"$boot_count\" != \"null\" ] && [ \"$boot_count\" != \"$last_boot\" ]; then "
                + "settings put global " + SettingsKeys.ENABLED + " 0; "
                + "settings put global " + SettingsKeys.LAST_BOOT_COUNT + " \"$boot_count\"; "
                + "last_boot=$boot_count; echo __TL_BOOT_RESET__; fi; "
                + "echo __TL_BOOT_COUNT__; echo \"$boot_count\"; "
                + "echo __TL_LAST_BOOT__; echo \"$last_boot\"; "
                + "echo __TL_BOOT_COMPLETED__; echo \"$boot_completed\"; "
                + "echo __TL_ENABLED__; settings get global " + SettingsKeys.ENABLED + "; "
                + "echo __TL_POWER__; settings get global " + SettingsKeys.POWER_TAKEOVER + "; "
                + "echo __TL_HIDE_ICONS__; settings get global " + SettingsKeys.HIDE_STATUS_ICONS + "; "
                + "echo __TL_TIMEOUT__; settings get global " + SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT + "; "
                + "echo __TL_AUTO_DIM__; settings get global " + SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM;
        Result result = run(command, 25, 32768);
        if (!result.isSuccess()) {
            return new SettingsSnapshot(false, false, false, true, false, false,
                    result.output.isEmpty() ? "Root command failed (exit " + result.exitCode + ")" : result.output.trim());
        }

        String uid = null;
        String bootCount = null;
        String lastBoot = null;
        String bootCompleted = null;
        String enabled = null;
        String power = null;
        String hideIcons = null;
        String timeout = null;
        String autoDim = null;
        String section = "";
        for (String raw : result.output.split("\\r?\\n")) {
            String line = raw.trim();
            if (line.startsWith("__TL_")) {
                if ("__TL_UID__".equals(line)) section = "uid";
                else if ("__TL_BOOT_COUNT__".equals(line)) section = "boot_count";
                else if ("__TL_LAST_BOOT__".equals(line)) section = "last_boot";
                else if ("__TL_BOOT_COMPLETED__".equals(line)) section = "boot_completed";
                else if ("__TL_ENABLED__".equals(line)) section = "enabled";
                else if ("__TL_POWER__".equals(line)) section = "power";
                else if ("__TL_HIDE_ICONS__".equals(line)) section = "hide";
                else if ("__TL_TIMEOUT__".equals(line)) section = "timeout";
                else if ("__TL_AUTO_DIM__".equals(line)) section = "dim";
                continue;
            }
            if (line.isEmpty()) continue;
            switch (section) {
                case "uid": if (uid == null) uid = line; break;
                case "boot_count": if (bootCount == null) bootCount = line; break;
                case "last_boot": if (lastBoot == null) lastBoot = line; break;
                case "boot_completed": if (bootCompleted == null) bootCompleted = line; break;
                case "enabled": if (enabled == null) enabled = line; break;
                case "power": if (power == null) power = line; break;
                case "hide": if (hideIcons == null) hideIcons = line; break;
                case "timeout": if (timeout == null) timeout = line; break;
                case "dim": if (autoDim == null) autoDim = line; break;
                default: break;
            }
        }

        if (!"0".equals(uid)) {
            return new SettingsSnapshot(false, false, false, true, false, false,
                    "Root access was not granted by su.");
        }
        // The Control App also presents the master switch as OFF until this boot has
        // a matching boot marker, even if an old persistent ENABLED value remains.
        boolean bootSessionReady = "1".equals(bootCompleted)
                && bootCount != null && !"null".equals(bootCount)
                && bootCount.equals(lastBoot);
        // Unset hide-status-icons key defaults to ON for the requested blank lockscreen.
        return new SettingsSnapshot(true, bootSessionReady && "1".equals(enabled), "1".equals(power),
                hideIcons == null || "null".equals(hideIcons) || "1".equals(hideIcons),
                timeout == null || "null".equals(timeout) || "1".equals(timeout),
                autoDim == null || "null".equals(autoDim) || "1".equals(autoDim), "");
    }

    static Result writeBoolean(String key, boolean value) {
        if (!isAllowedKey(key)) return new Result(2, "Refusing unknown settings key.");
        String expected = value ? "1" : "0";
        String command;
        if (SettingsKeys.ENABLED.equals(key) && value) {
            // Master ON is a per-boot opt-in. Mark the current boot before writing ON,
            // matching the ADB helper and preserving the automatic OFF-after-reboot rule.
            command = "boot_completed=$(getprop sys.boot_completed); "
                    + "[ \"$boot_completed\" = \"1\" ] || { echo __TL_BOOT_NOT_READY__; exit 3; }; "
                    + "boot_count=$(settings get global boot_count 2>/dev/null); "
                    + "if [ -z \"$boot_count\" ] || [ \"$boot_count\" = \"null\" ] || [ \"$boot_count\" = \"-1\" ]; then boot_count=$(getprop sys.boot_count); fi; "
                    + "[ -n \"$boot_count\" ] && [ \"$boot_count\" != \"null\" ] && [ \"$boot_count\" != \"-1\" ] || { echo __TL_BOOT_COUNT_UNAVAILABLE__; exit 4; }; "
                    + "settings put global " + SettingsKeys.LAST_BOOT_COUNT + " \"$boot_count\" && "
                    + "marker_actual=$(settings get global " + SettingsKeys.LAST_BOOT_COUNT + ") && [ \"$marker_actual\" = \"$boot_count\" ] && ";
        } else {
            command = "";
        }
        command += "settings put global " + key + " " + expected
                + " && actual=$(settings get global " + key + ")"
                + " && [ \"$actual\" = \"" + expected + "\" ]"
                + " && (am broadcast --user 0 -a " + RuntimeConfig.ACTION_CONFIG_CHANGED
                + " -p com.android.systemui >/dev/null 2>&1 || true)"
                + " && echo __TL_WRITE_OK__ actual=$actual";
        Result result = run(command, 25, 32768);
        if (result.isSuccess() && result.output.contains("__TL_WRITE_OK__")) return result;
        if (result.isSuccess()) return new Result(1, result.output + "\nSettings write was not confirmed.");
        return result;
    }

    static Result readDebugLog() {
        // Read only this module's tag. Keep the result bounded for the UI clipboard.
        return run("logcat -d -v threadtime -t 1000 TransparentLock:V '*:S'", 25, 131072);
    }

    private static boolean isAllowedKey(String key) {
        return SettingsKeys.ENABLED.equals(key)
                || SettingsKeys.POWER_TAKEOVER.equals(key)
                || SettingsKeys.HIDE_STATUS_ICONS.equals(key)
                || SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)
                || SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM.equals(key);
    }

    private static Result run(String command, int timeoutSeconds, int maxOutputBytes) {
        Process process = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        Thread reader = null;
        try {
            process = new ProcessBuilder("su", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            final Process child = process;
            reader = new Thread(() -> {
                try (InputStream input = child.getInputStream()) {
                    byte[] buffer = new byte[2048];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        synchronized (output) {
                            if (output.size() < maxOutputBytes) {
                                int allowed = Math.min(count, maxOutputBytes - output.size());
                                output.write(buffer, 0, allowed);
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // Stream is closed when the process exits or is destroyed.
                }
            }, "TransparentLockRootReader");
            reader.setDaemon(true);
            reader.start();

            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (reader != null) reader.join(500);
                return new Result(124, "Root command timed out. Check the root manager permission prompt.");
            }
            if (reader != null) reader.join(1000);
            String text;
            synchronized (output) {
                text = output.toString(StandardCharsets.UTF_8.name());
            }
            return new Result(process.exitValue(), text);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return new Result(130, "Root command interrupted.");
        } catch (Exception error) {
            return new Result(1, error.getClass().getSimpleName() + ": " + error.getMessage());
        } finally {
            if (process != null) process.destroy();
        }
    }

    private RootShell() {}
}
