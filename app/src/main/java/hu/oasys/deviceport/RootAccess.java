package hu.oasys.deviceport;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded, read-only root access helpers for Android device diagnostics.
 * Root is trusted only after an exact UID 0 check.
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
        public final byte[] data;
        public final String message;

        private Result(Status status, boolean granted, int exitCode, byte[] data, String message) {
            this.status = status;
            this.granted = granted;
            this.exitCode = exitCode;
            this.data = data == null ? new byte[0] : data;
            this.output = new String(this.data, StandardCharsets.UTF_8);
            this.message = message == null ? "" : message;
        }
    }

    private RootAccess() { }

    public static Result probe() {
        Result result = execute("id -u", 30000, 4096);
        if (result.status == Status.NOT_INSTALLED || result.status == Status.TIMEOUT
                || result.status == Status.ERROR) return result;
        if (isUidZero(result.exitCode, result.output)) {
            return new Result(Status.GRANTED, true, result.exitCode, result.data,
                    "Root access granted (UID 0).");
        }
        return new Result(Status.DENIED, false, result.exitCode, result.data,
                "Root access was denied or is not active.");
    }

    static boolean isUidZero(int exitCode, String output) {
        return exitCode == 0 && output != null && "0".equals(output.trim());
    }

    /** Executes a fixed read-only command only after revalidating UID 0 in the root shell. */
    public static Result runReadOnly(String command, long timeoutMs, int maxBytes) {
        if (command == null || command.trim().isEmpty()) {
            return new Result(Status.ERROR, false, -1, new byte[0], "Empty root command.");
        }
        Result result = execute(withRootGuard(command), timeoutMs, maxBytes);
        if (result.status == Status.TIMEOUT || result.status == Status.NOT_INSTALLED
                || result.status == Status.ERROR) return result;
        if (result.exitCode == 0) {
            return new Result(Status.OK, true, result.exitCode, result.data, "Read-only root query completed.");
        }
        return new Result(Status.COMMAND_FAILED, false, result.exitCode, result.data,
                "Root query failed with exit code " + result.exitCode + ".");
    }

    /** Reads a raw binary file (currently the active FDT blob) through the root shell. */
    public static Result runReadOnlyBinary(String command, long timeoutMs, int maxBytes) {
        if (command == null || command.trim().isEmpty()) {
            return new Result(Status.ERROR, false, -1, new byte[0], "Empty root command.");
        }
        Result result = execute(withRootGuard(command), timeoutMs, maxBytes);
        if (result.status == Status.TIMEOUT || result.status == Status.NOT_INSTALLED
                || result.status == Status.ERROR) return result;
        if (result.exitCode == 0 && result.data.length > 0) {
            return new Result(Status.OK, true, result.exitCode, result.data, "Binary root query completed.");
        }
        return new Result(Status.COMMAND_FAILED, false, result.exitCode, result.data,
                "The requested binary kernel file is not available.");
    }

    private static String withRootGuard(String command) {
        return "if [ \"$(id -u 2>/dev/null)\" != \"0\" ]; then " +
                "echo 'ERROR: root shell is not UID 0'; exit 126; fi\n" +
                command + "\n";
    }

    /**
     * Driver inventory. Every optional read is guarded and the script deliberately
     * exits zero after producing a report, even when a particular sysfs attribute
     * is absent on this kernel. This prevents a final [ -r ... ] test from making
     * a successful partial inventory look like a failed root operation.
     */
    public static String driverInventoryCommand() {
        return "echo '=== ROOT ACCESS ==='; id; " +
                "echo '=== KERNEL ==='; cat /proc/version 2>/dev/null || echo 'KERNEL_VERSION_UNAVAILABLE'; " +
                "echo '=== LOADED KERNEL MODULES (/proc/modules) ==='; " +
                "if [ -r /proc/modules ]; then cat /proc/modules; else echo 'MODULE_LIST_NOT_EXPOSED'; fi; " +
                "for bus in platform i2c spi usb mmc pci mipi-dsi iio amba coresight firmware serio virtio; do " +
                "base=/sys/bus/$bus; [ -d \"$base\" ] || continue; " +
                "echo; echo \"=== BUS: $bus / DEVICES ===\"; " +
                "for d in \"$base\"/devices/*; do [ -e \"$d\" ] || continue; " +
                "name=${d##*/}; echo \"DEVICE=$name\"; " +
                "if [ -L \"$d/driver\" ]; then link=$(readlink \"$d/driver\" 2>/dev/null); echo \"BOUND_DRIVER=${link##*/}\"; " +
                "else echo 'BOUND_DRIVER=UNBOUND'; fi; " +
                "if [ -r \"$d/modalias\" ]; then printf 'MODALIAS='; tr '\\000' ' ' < \"$d/modalias\"; echo; fi; " +
                "if [ -r \"$d/uevent\" ]; then sed -n '1,10p' \"$d/uevent\" 2>/dev/null; fi; " +
                "if [ -r \"$d/of_node/compatible\" ]; then printf 'OF_COMPATIBLE='; tr '\\000' '|' < \"$d/of_node/compatible\"; echo; fi; " +
                "done; " +
                "echo \"=== REGISTERED DRIVERS: $bus ===\"; " +
                "for d in \"$base\"/drivers/*; do [ -e \"$d\" ] || continue; " +
                "echo \"DRIVER=${d##*/}\"; " +
                "if [ -L \"$d/module\" ]; then link=$(readlink \"$d/module\" 2>/dev/null); echo \"DRIVER_MODULE=${link##*/}\"; fi; " +
                "done; done; " +
                "echo; echo '=== DEVICE TREE ROOT ==='; " +
                "for f in /proc/device-tree/model /sys/firmware/devicetree/base/model; do " +
                "if [ -r \"$f\" ]; then printf 'MODEL='; tr '\\000' '|' < \"$f\"; echo; break; fi; done; " +
                "for f in /proc/device-tree/compatible /sys/firmware/devicetree/base/compatible; do " +
                "if [ -r \"$f\" ]; then printf 'COMPATIBLE='; tr '\\000' '|' < \"$f\"; echo; break; fi; done; " +
                "echo; echo '=== THERMAL ZONES ==='; " +
                "for z in /sys/class/thermal/thermal_zone*; do [ -d \"$z\" ] || continue; " +
                "type=''; temp=''; [ -r \"$z/type\" ] && type=$(cat \"$z/type\" 2>/dev/null); " +
                "[ -r \"$z/temp\" ] && temp=$(cat \"$z/temp\" 2>/dev/null); " +
                "echo \"THERMAL|${z##*/}|$type|$temp\"; done; " +
                "echo; echo '=== DEVFREQ / GPU ==='; " +
                "for d in /sys/class/devfreq/*; do [ -d \"$d\" ] || continue; " +
                "name=${d##*/}; echo \"DEVFREQ=$name\"; " +
                "for a in name cur_freq min_freq max_freq governor load utilization gpu_busy_percentage; do " +
                "if [ -r \"$d/$a\" ]; then printf '%s=' \"$a\"; cat \"$d/$a\" 2>/dev/null; fi; done; done; " +
                "for f in /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/gpu_busy; do " +
                "if [ -r \"$f\" ]; then printf 'GPU_LOAD='; cat \"$f\" 2>/dev/null; break; fi; done; " +
                "echo; echo '=== POWER SUPPLY ==='; " +
                "for d in /sys/class/power_supply/*; do [ -d \"$d\" ] || continue; echo \"POWER_SUPPLY=${d##*/}\"; " +
                "for a in type status health capacity voltage_now current_now temp present; do " +
                "if [ -r \"$d/$a\" ]; then printf '%s=' \"$a\"; cat \"$d/$a\" 2>/dev/null; fi; done; done; " +
                "exit 0";
    }

    /** Reads selected root-visible live telemetry values as simple key/value records. */
    public static String liveMetricsCommand() {
        return "f=/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq; " +
                "[ -r \"$f\" ] || f=/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_cur_freq; " +
                "if [ -r \"$f\" ]; then printf 'CPU0_FREQ_KHZ='; cat \"$f\"; fi; " +
                "for f in /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage /sys/class/kgsl/kgsl-3d0/gpu_busy; do " +
                "if [ -r \"$f\" ]; then printf 'GPU_LOAD='; cat \"$f\"; break; fi; done; " +
                "for d in /sys/class/devfreq/*; do [ -d \"$d\" ] || continue; " +
                "name=${d##*/}; low=$(echo \"$name\" | tr '[:upper:]' '[:lower:]'); " +
                "case \"$low\" in *gpu*|*mali*|*ged*) " +
                "for a in load utilization gpu_busy_percentage; do " +
                "if [ -r \"$d/$a\" ]; then printf 'GPU_LOAD='; cat \"$d/$a\"; break 2; fi; done;; esac; done; " +
                "for z in /sys/class/thermal/thermal_zone*; do [ -d \"$z\" ] || continue; " +
                "type=''; temp=''; [ -r \"$z/type\" ] && type=$(cat \"$z/type\" 2>/dev/null); " +
                "[ -r \"$z/temp\" ] && temp=$(cat \"$z/temp\" 2>/dev/null); " +
                "[ -n \"$temp\" ] && echo \"THERMAL|${z##*/}|$type|$temp\"; done; exit 0";
    }

    public static String bootDiagnosticsCommand() {
        return "echo '=== BOOT COMMAND LINE ==='; " +
                "if [ -r /proc/cmdline ]; then cat /proc/cmdline; else echo 'PROC_CMDLINE_UNAVAILABLE'; fi; " +
                "echo; echo '=== BOOT CONFIG ==='; " +
                "if [ -r /proc/bootconfig ]; then cat /proc/bootconfig; else echo 'BOOTCONFIG_UNAVAILABLE'; fi; " +
                "echo; echo '=== KERNEL VERSION ==='; " +
                "if [ -r /proc/version ]; then cat /proc/version; else uname -a; fi; exit 0";
    }

    public static String fdtBlobCommand() {
        return "for f in /sys/firmware/fdt /sys/firmware/devicetree/fdt /proc/device-tree/fdt; do " +
                "if [ -r \"$f\" ] && [ -f \"$f\" ]; then cat \"$f\"; exit 0; fi; done; exit 4";
    }

    /**
     * Text fallback when the kernel does not export a single FDT blob.
     * Dumps up to 1200 live DT properties. Known string properties are decoded;
     * binary properties are emitted as hex. Identity/credential-like names are skipped.
     */
    public static String deviceTreeInventoryCommand() {
        return "base=''; " +
                "for b in /proc/device-tree /sys/firmware/devicetree/base; do " +
                "if [ -d \"$b\" ]; then base=\"$b\"; break; fi; done; " +
                "if [ -z \"$base\" ]; then echo 'DEVICE_TREE_NOT_EXPOSED'; exit 0; fi; " +
                "echo \"DEVICE_TREE_BASE=$base\"; " +
                "if [ -r \"$base/model\" ]; then printf 'MODEL='; tr '\\000' '|' < \"$base/model\"; echo; fi; " +
                "if [ -r \"$base/compatible\" ]; then printf 'COMPATIBLE='; tr '\\000' '|' < \"$base/compatible\"; echo; fi; " +
                "find \"$base\" -type f 2>/dev/null | sort | head -n 1200 | while IFS= read -r f; do " +
                "rel=${f#\"$base\"/}; name=${rel##*/}; " +
                "case \"$name\" in *serial*|*mac*|*imei*|*meid*|*token*|*secret*|*password*) continue;; esac; " +
                "printf '\\n[%s] ' \"$rel\"; " +
                "case \"$name\" in model|compatible|name|status|device_type|clock-names|regulator-name|label|bootargs) " +
                "tr '\\000' '|' < \"$f\" 2>/dev/null;; " +
                "*) od -An -tx1 -v \"$f\" 2>/dev/null | tr '\\n' ' ';; esac; " +
                "done; exit 0";
    }

    private static Result execute(String command, long timeoutMs, int maxBytes) {
        if (command == null || command.trim().isEmpty() || maxBytes <= 0 || timeoutMs <= 0) {
            return new Result(Status.ERROR, false, -1, new byte[0], "Invalid root query.");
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
            byte[] data = output.toByteArray();
            if (timedOut.get()) {
                return new Result(Status.TIMEOUT, false, -1, data, "Root command timed out.");
            }
            return new Result(exit == 0 ? Status.OK : Status.COMMAND_FAILED,
                    false, exit, data, exit == 0 ? "OK" : "The su command returned a non-zero status.");
        } catch (IOException e) {
            if (process != null) process.destroy();
            return new Result(Status.NOT_INSTALLED, false, -1, new byte[0],
                    "The su binary or root manager could not be started.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) process.destroy();
            return new Result(Status.ERROR, false, -1, new byte[0], "Root query was interrupted.");
        } catch (Exception e) {
            if (process != null) process.destroy();
            return new Result(Status.ERROR, false, -1, new byte[0],
                    "Root query error: " + e.getClass().getSimpleName());
        }
    }
}