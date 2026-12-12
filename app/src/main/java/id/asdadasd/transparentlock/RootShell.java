package id.asdadasd.transparentlock;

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
        final String error;

        SettingsSnapshot(boolean root, boolean enabled, boolean powerTakeover, String error) {
            this.root = root;
            this.enabled = enabled;
            this.powerTakeover = powerTakeover;
            this.error = error == null ? "" : error;
        }
    }

    static SettingsSnapshot readSettings() {
        String command = "echo __TL_UID__; id -u; "
                + "echo __TL_ENABLED__; settings get global " + SettingsKeys.ENABLED + "; "
                + "echo __TL_POWER__; settings get global " + SettingsKeys.POWER_TAKEOVER;
        Result result = run(command);
        if (!result.isSuccess()) {
            return new SettingsSnapshot(false, false, false,
                    result.output.isEmpty() ? "Root command failed (exit " + result.exitCode + ")" : result.output.trim());
        }

        String uid = null;
        String enabled = null;
        String power = null;
        String section = "";
        for (String raw : result.output.split("\\r?\\n")) {
            String line = raw.trim();
            if ("__TL_UID__".equals(line)) { section = "uid"; continue; }
            if ("__TL_ENABLED__".equals(line)) { section = "enabled"; continue; }
            if ("__TL_POWER__".equals(line)) { section = "power"; continue; }
            if (line.isEmpty()) continue;
            if ("uid".equals(section) && uid == null) uid = line;
            else if ("enabled".equals(section) && enabled == null) enabled = line;
            else if ("power".equals(section) && power == null) power = line;
        }

        if (!"0".equals(uid)) {
            return new SettingsSnapshot(false, false, false, "Root access was not granted by su.");
        }
        return new SettingsSnapshot(true, "1".equals(enabled), "1".equals(power), "");
    }

    static Result writeBoolean(String key, boolean value) {
        if (!SettingsKeys.ENABLED.equals(key) && !SettingsKeys.POWER_TAKEOVER.equals(key)) {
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
