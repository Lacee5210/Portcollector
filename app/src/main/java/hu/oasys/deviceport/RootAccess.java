package hu.oasys.deviceport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Root-state probe and bounded, read-only kernel inventory commands.
 * A granted state requires su -c id -u to exit successfully and return exactly 0.
 */
public final class RootAccess {
    public enum Status {
        GRANTED, DENIED, NOT_INSTALLED, TIMEOUT, ERROR, OK, COMMAND_FAILED
    }

    public static final class Result {
        public final Status status;
        public final boolean granted;
        public final int exitCode;
        public final String output;
        public final String message;

        private Result(Status status, boolean granted, int exitCode, String output, String message) {
            this.status = status;
            this.granted = granted;
            this.exitCode = exitCode;
            this.output = output == null ? "" : output;
            this.message = message == null ? "" : message;
        }
    }

    private RootAccess() { }

    public static Result probe() {
        Result result = execute("id -u", 30000, 4096);
        if (result.status == Status.NOT_INSTALLED || result.status == Status.TIMEOUT
                || result.status == Status.ERROR) return result;
        if (isUidZero(result.exitCode, result.output)) {
            return new Result(Status.GRANTED, true, result.exitCode, result.output,
                    "A root-kezelő engedélyezte a hozzáférést (UID 0).");
        }
        return new Result(Status.DENIED, false, result.exitCode, result.output,
                "A root-hozzáférés megtagadva vagy nem aktív. Az alkalmazás root nélkül is használható.");
    }

    static boolean isUidZero(int exitCode, String output) {
        return exitCode == 0 && output != null && "0".equals(output.trim());
    }

    /** Runs only fixed, caller-authored read-only system queries. */
    public static Result runReadOnly(String command, long timeoutMs, int maxBytes) {
        Result result = execute(command, timeoutMs, maxBytes);
        if (result.status == Status.TIMEOUT || result.status == Status.NOT_INSTALLED
                || result.status == Status.ERROR) return result;
        if (result.exitCode == 0) {
            return new Result(Status.OK, true, result.exitCode, result.output,
                    "A root-parancs sikeresen lefutott.");
        }
        return new Result(Status.COMMAND_FAILED, false, result.exitCode, result.output,
                "A kernelinterfész egy része nem volt olvasható (exit " + result.exitCode + ").");
    }

    public static String driverInventoryCommand() {
        return "echo '=== LOADED KERNEL MODULES ==='; cat /proc/modules 2>/dev/null; " +
                "for bus in platform i2c spi usb mmc pci mipi-dsi iio amba coresight firmware serio virtio; do " +
                "root=/sys/bus/$bus; [ -d \"$root\" ] || continue; " +
                "echo; echo \"=== BUS: $bus / DEVICES ===\"; " +
                "for d in \"$root\"/devices/*; do [ -e \"$d\" ] || continue; " +
                "echo \"[DEVICE ${d##*/}]\"; " +
                "if [ -L \"$d/driver\" ]; then link=$(readlink \"$d/driver\" 2>/dev/null); echo \"driver=${link##*/}\"; " +
                "else echo 'driver=UNBOUND'; fi; " +
                "[ -r \"$d/modalias\" ] && { printf 'modalias='; cat \"$d/modalias\"; }; " +
                "[ -r \"$d/uevent\" ] && sed -n '1,12p' \"$d/uevent\"; " +
                "[ -r \"$d/of_node/compatible\" ] && { printf 'compatible='; tr '\\000' ',' < \"$d/of_node/compatible\"; echo; }; " +
                "done; echo \"=== REGISTERED DRIVERS: $bus ===\"; " +
                "for d in \"$root\"/drivers/*; do [ -e \"$d\" ] || continue; " +
                "echo \"DRIVER=${d##*/}\"; " +
                "if [ -L \"$d/module\" ]; then link=$(readlink \"$d/module\" 2>/dev/null); echo \"module=${link##*/}\"; fi; " +
                "done; done; " +
                "echo; echo '=== THERMAL ZONES ==='; " +
                "for z in /sys/class/thermal/thermal_zone*; do [ -d \"$z\" ] || continue; " +
                "echo \"[${z##*/}]\"; for a in type temp mode policy; do [ -r \"$z/$a\" ] && { printf '%s=' \"$a\"; cat \"$z/$a\"; }; done; done; " +
                "echo; echo '=== DEVFREQ / GPU ==='; " +
                "for d in /sys/class/devfreq/*; do [ -d \"$d\" ] || continue; echo \"[${d##*/}]\"; " +
                "for a in name cur_freq min_freq max_freq governor load utilization gpu_busy_percentage; do " +
                "[ -r \"$d/$a\" ] && { printf '%s=' \"$a\"; cat \"$d/$a\"; }; done; done; " +
                "echo; echo '=== POWER SUPPLY ==='; " +
                "for d in /sys/class/power_supply/*; do [ -d \"$d\" ] || continue; echo \"[${d##*/}]\"; " +
                "for a in type status health capacity voltage_now current_now temp present; do " +
                "[ -r \"$d/$a\" ] && { printf '%s=' \"$a\"; cat \"$d/$a\"; }; done; done";
    }

    private static Result execute(String command, long timeoutMs, int maxBytes) {
        if (command == null || command.trim().isEmpty() || maxBytes <= 0 || timeoutMs <= 0) {
            return new Result(Status.ERROR, false, -1, "", "Érvénytelen root-lekérdezés.");
        }
        Process process = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            process = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            final Process monitored = process;
            final InputStream stream = process.getInputStream();
            final int limit = maxBytes;
            Thread reader = new Thread(() -> {
                byte[] buffer = new byte[8192];
                int total = 0;
                try (InputStream in = stream) {
                    int count;
                    while ((count = in.read(buffer)) != -1) {
                        int allowed = Math.min(count, Math.max(0, limit - total));
                        if (allowed > 0) output.write(buffer, 0, allowed);
                        total += count;
                    }
                } catch (IOException ignored) { }
            }, "portcollector-root-output");
            reader.setDaemon(true);
            reader.start();

            AtomicBoolean completed = new AtomicBoolean(false);
            AtomicBoolean timedOut = new AtomicBoolean(false);
            Thread watchdog = new Thread(() -> {
                try {
                    Thread.sleep(timeoutMs);
                    if (!completed.get()) {
                        try {
                            monitored.exitValue();
                        } catch (IllegalThreadStateException active) {
                            timedOut.set(true);
                            monitored.destroy();
                        }
                    }
                } catch (InterruptedException ignored) { }
            }, "portcollector-root-timeout");
            watchdog.setDaemon(true);
            watchdog.start();

            int exit = process.waitFor();
            completed.set(true);
            watchdog.interrupt();
            reader.join(1500);
            String text = new String(output.toByteArray(), StandardCharsets.UTF_8);
            if (timedOut.get()) {
                return new Result(Status.TIMEOUT, false, -1, text,
                        "A root-parancs időtúllépés miatt leállt.");
            }
            return new Result(exit == 0 ? Status.OK : Status.COMMAND_FAILED,
                    false, exit, text, exit == 0 ? "OK" : "A su parancs hibakóddal tért vissza.");
        } catch (IOException e) {
            if (process != null) process.destroy();
            return new Result(Status.NOT_INSTALLED, false, -1, "",
                    "Nem található vagy nem indítható a su bináris / root-kezelő.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) process.destroy();
            return new Result(Status.ERROR, false, -1, "", "A root-ellenőrzés megszakadt.");
        } catch (Exception e) {
            if (process != null) process.destroy();
            return new Result(Status.ERROR, false, -1, "", "Root-ellenőrzési hiba: " + e.getClass().getSimpleName());
        }
    }
}
