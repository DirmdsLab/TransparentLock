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

        boolean isSuccess() {
            return exitCode == 0;
        }
    }

    static final class SettingsSnapshot {
        final boolean root;
        final boolean enabled;
        final boolean powerTakeover;
        final boolean disableLockscreenTimeout;
        final boolean disableLockscreenAutoDim;
        final String error;

        SettingsSnapshot(boolean root, boolean enabled, boolean powerTakeover,
                boolean disableLockscreenTimeout, boolean disableLockscreenAutoDim, String error) {
            this.root = root;
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
            this.disableLockscreenTimeout = disableLockscreenTimeout;
            this.disableLockscreenAutoDim = disableLockscreenAutoDim;
            this.error = error == null ? "" : error;
        }
    }

    static SettingsSnapshot readSettings() {
        String command = "echo __TL_UID__; id -u; "
                + "echo __TL_ENABLED__; settings get global " + SettingsKeys.ENABLED + "; "
                + "echo __TL_POWER__; settings get global " + SettingsKeys.POWER_TAKEOVER + "; "
                + "echo __TL_TIMEOUT__; settings get global " + SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT + "; "
                + "echo __TL_AUTODIM__; settings get global " + SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM;
        Result result = run(command);
        if (!result.isSuccess()) {
            return new SettingsSnapshot(false, false, false, true, true,
                    result.output.isEmpty() ? "Root command failed (exit " + result.exitCode + ")" : result.output.trim());
        }

        String uid = null;
        String enabled = null;
        String power = null;
        String timeout = null;
        String autoDim = null;
        String section = "";
        for (String raw : result.output.split("\\r?\\n")) {
            String line = raw.trim();
            if ("__TL_UID__".equals(line)) { section = "uid"; continue; }
            if ("__TL_ENABLED__".equals(line)) { section = "enabled"; continue; }
            if ("__TL_POWER__".equals(line)) { section = "power"; continue; }
            if ("__TL_TIMEOUT__".equals(line)) { section = "timeout"; continue; }
            if ("__TL_AUTODIM__".equals(line)) { section = "autoDim"; continue; }
            if (line.isEmpty()) continue;
            if ("uid".equals(section) && uid == null) uid = line;
            else if ("enabled".equals(section) && enabled == null) enabled = line;
            else if ("power".equals(section) && power == null) power = line;
            else if ("timeout".equals(section) && timeout == null) timeout = line;
            else if ("autoDim".equals(section) && autoDim == null) autoDim = line;
        }

        if (!"0".equals(uid)) {
            return new SettingsSnapshot(false, false, false, true, true,
                    "Root access was not granted by su.");
        }
        // New lockscreen options default to enabled on an upgraded installation.
        boolean timeoutEnabled = timeout == null || "null".equalsIgnoreCase(timeout) || "1".equals(timeout);
        boolean autoDimEnabled = autoDim == null || "null".equalsIgnoreCase(autoDim) || "1".equals(autoDim);
        return new SettingsSnapshot(true, "1".equals(enabled), "1".equals(power),
                timeoutEnabled, autoDimEnabled, "");
    }

    static Result writeBoolean(String key, boolean value) {
        if (!SettingsKeys.ENABLED.equals(key)
                && !SettingsKeys.POWER_TAKEOVER.equals(key)
                && !SettingsKeys.DISABLE_LOCKSCREEN_TIMEOUT.equals(key)
                && !SettingsKeys.DISABLE_LOCKSCREEN_AUTO_DIM.equals(key)) {
            return new Result(2, "Refusing unknown settings key.");
        }
        String command = "settings put global " + key + " " + (value ? "1" : "0")
                + " && echo __TL_WRITE_OK__";
        Result result = run(command);
        if (result.isSuccess() && result.output.contains("__TL_WRITE_OK__")) return result;
        if (result.isSuccess()) return new Result(1, result.output + "\nSettings write was not confirmed.");
        return result;
    }

    private static Result run(String command) {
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
                    byte[] buffer = new byte[1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        synchronized (output) {
                            if (output.size() < 32768) {
                                int allowed = Math.min(count, 32768 - output.size());
                                output.write(buffer, 0, allowed);
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // A timed-out process closes this stream when destroyed.
                }
            }, "TransparentLockRootReader");
            reader.setDaemon(true);
            reader.start();

            if (!process.waitFor(25, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (reader != null) reader.join(500);
                return new Result(124, "Root command timed out. Check the Magisk superuser prompt.");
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
