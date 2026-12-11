package hu.oasys.deviceport;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Extended cross-device sysfs/procfs inventory. It records descriptive metadata only;
 * raw block-device contents, credentials and user files are deliberately out of scope.
 */
public final class DeviceInventoryCollector {
    private static final int MAX_FILE = 2 * 1024 * 1024;
    private static final int MAX_TOTAL = 14 * 1024 * 1024;

    private DeviceInventoryCollector() { }

    public static void collect(Context context, ZipOutputStream zip, boolean rootGranted) {
        try {
            collectProcSnapshots(zip);
            collectCpuTopology(zip);
            collectSysfsDirectories(zip);
            collectModules(zip);
            collectRegisteredDrivers(zip);
            collectSoc(zip);
            collectFirmwareNames(zip);
            collectMediaCodecs(zip);
            if (rootGranted) collectRootMemoryAndKernel(zip);
        } catch (Exception ignored) {
            addText(zip, "extended/collector_status.txt",
                    "The extended inventory collector stopped after a non-fatal error. Base device diagnostics remain in the archive.\n");
        }
    }

    private static void collectProcSnapshots(ZipOutputStream zip) {
        String[][] files = {
                {"/proc/stat", "kernel/proc_stat.txt"},
                {"/proc/diskstats", "storage/proc_diskstats.txt"},
                {"/proc/net/dev", "network/proc_net_dev.txt"},
                {"/proc/net/route", "network/proc_net_route.txt"},
                {"/proc/net/arp", "network/proc_net_arp.txt"},
                {"/proc/bus/input/devices", "hardware/input_devices.txt"},
                {"/proc/vmstat", "memory/proc_vmstat.txt"},
                {"/proc/zoneinfo", "memory/proc_zoneinfo.txt"},
                {"/proc/buddyinfo", "memory/proc_buddyinfo.txt"},
                {"/proc/softirqs", "kernel/proc_softirqs.txt"},
                {"/proc/schedstat", "kernel/proc_schedstat.txt"},
                {"/proc/swaps", "memory/proc_swaps.txt"},
                {"/proc/pressure/cpu", "memory/pressure_cpu.txt"},
                {"/proc/pressure/memory", "memory/pressure_memory.txt"},
                {"/proc/pressure/io", "memory/pressure_io.txt"},
                {"/sys/devices/system/cpu/possible", "hardware/cpu_possible.txt"},
                {"/sys/devices/system/cpu/isolated", "hardware/cpu_isolated.txt"},
                {"/sys/devices/system/cpu/kernel_max", "hardware/cpu_kernel_max.txt"},
                {"/sys/kernel/uevent_seqnum", "kernel/uevent_seqnum.txt"},
                {"/sys/firmware/uefi/fw_platform_size", "boot/uefi_platform_size.txt"}
        };
        for (String[] item : files) addFile(zip, item[0], item[1], MAX_FILE);
    }

    private static void collectCpuTopology(ZipOutputStream zip) {
        File root = new File("/sys/devices/system/cpu");
        File[] cpus = root.listFiles((dir, name) -> name.matches("cpu[0-9]+"));
        if (cpus == null) return;
        Arrays.sort(cpus, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String[] attrs = {
                "online", "topology/physical_package_id", "topology/core_id",
                "topology/cluster_id", "topology/thread_siblings_list",
                "topology/core_siblings_list", "cpu_capacity",
                "cpufreq/scaling_cur_freq", "cpufreq/scaling_min_freq",
                "cpufreq/scaling_max_freq", "cpufreq/cpuinfo_min_freq",
                "cpufreq/cpuinfo_max_freq", "cpufreq/scaling_available_frequencies",
                "cpuidle/state0/name", "cpuidle/state0/desc",
                "cache/index0/level", "cache/index0/type", "cache/index0/size",
                "cache/index1/level", "cache/index1/type", "cache/index1/size",
                "cache/index2/level", "cache/index2/type", "cache/index2/size"
        };
        StringBuilder out = new StringBuilder();
        for (File cpu : cpus) {
            out.append("[").append(cpu.getName()).append("]\n");
            for (String attr : attrs) appendFile(out, new File(cpu, attr), attr, 32768);
            out.append('\n');
            if (out.length() > MAX_FILE) break;
        }
        addText(zip, "hardware/cpu_topology.txt", out.toString());
    }

    private static void collectSysfsDirectories(ZipOutputStream zip) {
        String[] roots = {
                "/sys/class/input", "/sys/class/drm", "/sys/class/video4linux",
                "/sys/class/media", "/sys/class/sound", "/sys/class/graphics",
                "/sys/class/mmc_host", "/sys/class/tty", "/sys/class/scsi_host",
                "/sys/bus/mmc/devices", "/sys/bus/pci/devices",
                "/sys/bus/serio/devices", "/sys/bus/virtio/devices",
                "/sys/bus/mipi-dsi/devices", "/sys/bus/iio/devices",
                "/sys/bus/amba/devices", "/sys/bus/coresight/devices",
                "/sys/bus/firmware/devices", "/sys/class/firmware",
                "/sys/class/devfreq", "/sys/class/regulator",
                "/sys/class/power_supply", "/sys/class/leds", "/sys/class/rtc",
                "/sys/class/watchdog", "/sys/class/powercap", "/sys/class/phy",
                "/sys/class/remoteproc", "/sys/class/iio", "/sys/class/sensors"
        };
        String[] attrs = {
                "name", "uevent", "modalias", "dev", "type", "enabled", "status",
                "device/uevent", "device/modalias", "device/of_node/compatible",
                "device/of_node/status", "of_node/compatible", "of_node/status",
                "of_node/reg", "of_node/interrupts", "of_node/clock-names",
                "driver/module/uevent", "power/runtime_status", "power/control",
                "idVendor", "idProduct", "manufacturer", "product", "version",
                "modes", "mode", "edid", "cur_freq", "available_frequencies",
                "max_freq", "min_freq", "load", "utilization", "governor",
                "target_freq", "scaling_cur_freq", "scaling_min_freq", "scaling_max_freq",
                "capacity", "temp", "temp1_input", "voltage_now", "current_now",
                "health", "present", "online", "runtime_status", "runtime_active_time",
                "runtime_suspended_time", "autosuspend_delay_ms", "gpu_busy_percentage",
                "current_link_speed", "current_link_width", "vendor", "device", "class",
                "revision", "state", "brightness"
        };
        for (String root : roots) {
            File dir = new File(root);
            File[] entries = dir.listFiles();
            if (entries == null) continue;
            Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder out = new StringBuilder();
            int count = 0;
            for (File entry : entries) {
                if (count++ >= 300) break;
                out.append("[").append(entry.getName()).append("]\n");
                try {
                    File driver = new File(entry, "driver");
                    if (driver.exists()) out.append("driver=").append(driver.getCanonicalFile().getName()).append('\n');
                    File device = new File(entry, "device");
                    if (device.exists()) out.append("device=").append(device.getCanonicalFile().getName()).append('\n');
                } catch (Exception ignored) { }
                for (String attr : attrs) appendFile(out, new File(entry, attr), attr, 32768);
                out.append('\n');
                if (out.length() > MAX_FILE) break;
            }
            if (out.length() > 0) addText(zip, "hardware/inventory_" + sanitize(root) + ".txt", out.toString());
        }

        File netRoot = new File("/sys/class/net");
        File[] nets = netRoot.listFiles();
        if (nets != null) {
            Arrays.sort(nets, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder net = new StringBuilder();
            for (File iface : nets) {
                net.append("[").append(iface.getName()).append("]\n");
                for (String attr : new String[]{"operstate", "carrier", "mtu", "type", "speed",
                        "duplex", "statistics/rx_bytes", "statistics/tx_bytes",
                        "statistics/rx_packets", "statistics/tx_packets"}) {
                    appendFile(net, new File(iface, attr), attr, 8192);
                }
            }
            addText(zip, "network/interfaces.txt", net.toString());
        }
    }

    private static void collectModules(ZipOutputStream zip) {
        File root = new File("/sys/module");
        File[] modules = root.listFiles();
        if (modules == null) return;
        Arrays.sort(modules, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        StringBuilder out = new StringBuilder();
        for (File module : modules) {
            if (!module.isDirectory()) continue;
            out.append("[").append(module.getName()).append("]\n");
            for (String attr : new String[]{"taint", "refcnt", "coresize", "initsize", "initstate",
                    "srcversion", "version", "uevent", "notes/.note.gnu.build-id"}) {
                appendFile(out, new File(module, attr), attr, 32768);
            }
            File holders = new File(module, "holders");
            File[] holderFiles = holders.listFiles();
            if (holderFiles != null) {
                out.append("holders=");
                for (File holder : holderFiles) out.append(holder.getName()).append(' ');
                out.append('\n');
            }
            out.append('\n');
            if (out.length() > MAX_TOTAL) break;
        }
        addText(zip, "drivers/sys_module_inventory.txt", out.toString());
    }

    private static void collectRegisteredDrivers(ZipOutputStream zip) {
        String[] buses = {"platform", "i2c", "spi", "usb", "mmc", "pci", "mipi-dsi",
                "iio", "amba", "coresight", "firmware", "serio", "virtio"};
        for (String bus : buses) {
            File root = new File("/sys/bus/" + bus + "/drivers");
            File[] drivers = root.listFiles();
            if (drivers == null) continue;
            Arrays.sort(drivers, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder out = new StringBuilder();
            out.append("Bus: ").append(bus).append('\n');
            out.append("Registered drivers: ").append(drivers.length).append("\n\n");
            for (File driver : drivers) {
                if (!driver.exists()) continue;
                out.append("[").append(driver.getName()).append("]\n");
                File module = new File(driver, "module");
                try {
                    if (module.exists()) out.append("module=").append(module.getCanonicalFile().getName()).append('\n');
                } catch (Exception ignored) { }
                appendFile(out, new File(driver, "uevent"), "uevent", 8192);
                out.append('\n');
                if (out.length() > MAX_FILE) break;
            }
            if (out.length() > 0) addText(zip, "drivers/registered_" + sanitize(bus) + "_drivers.txt", out.toString());
        }
    }

    private static void collectSoc(ZipOutputStream zip) {
        String[] attrs = {"family", "machine", "soc_id", "revision", "vendor", "build_id"};
        StringBuilder out = new StringBuilder();
        File soc = new File("/sys/devices/soc0");
        for (String attr : attrs) appendFile(out, new File(soc, attr), attr, 65536);
        addText(zip, "hardware/soc0.txt", out.toString());
    }

    private static void collectFirmwareNames(ZipOutputStream zip) {
        String[] roots = {"/vendor/firmware", "/vendor/firmware_mnt", "/odm/firmware",
                "/system/etc/firmware", "/lib/firmware", "/vendor/etc/firmware"};
        StringBuilder out = new StringBuilder();
        for (String root : roots) {
            File dir = new File(root);
            File[] entries = dir.listFiles();
            if (entries == null) continue;
            Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            out.append("[").append(root).append("]\n");
            for (int i = 0; i < Math.min(entries.length, 1000); i++) {
                File item = entries[i];
                out.append(item.getName());
                if (item.isDirectory()) out.append('/');
                else out.append("  ").append(item.length()).append(" bytes");
                out.append('\n');
            }
            out.append('\n');
        }
        addText(zip, "firmware/firmware_file_inventory.txt", out.toString());
    }

    private static void collectMediaCodecs(ZipOutputStream zip) {
        try {
            MediaCodecList list = new MediaCodecList(MediaCodecList.ALL_CODECS);
            StringBuilder out = new StringBuilder();
            for (MediaCodecInfo info : list.getCodecInfos()) {
                out.append("[").append(info.getName()).append("]\n");
                out.append("encoder=").append(info.isEncoder()).append('\n');
                if (Build.VERSION.SDK_INT >= 29) {
                    out.append("hardware_accelerated=").append(info.isHardwareAccelerated()).append('\n');
                    out.append("software_only=").append(info.isSoftwareOnly()).append('\n');
                    out.append("vendor=").append(info.isVendor()).append('\n');
                }
                for (String type : info.getSupportedTypes()) out.append("mime=").append(type).append('\n');
                out.append('\n');
                if (out.length() > MAX_FILE) break;
            }
            addText(zip, "hardware/media_codecs.txt", out.toString());
        } catch (Exception e) {
            addText(zip, "hardware/media_codecs.txt", "MediaCodec inventory unavailable: "
                    + e.getClass().getSimpleName() + "\n");
        }
    }

    private static void collectRootMemoryAndKernel(ZipOutputStream zip) {
        addRootFile(zip, "root/kernel_vmstat.txt", "cat /proc/vmstat", MAX_FILE);
        addRootFile(zip, "root/kernel_zoneinfo.txt", "head -c 2097152 /proc/zoneinfo", MAX_FILE);
        addRootFile(zip, "root/kernel_buddyinfo.txt", "cat /proc/buddyinfo", MAX_FILE);
        addRootFile(zip, "root/kernel_slabinfo.txt", "head -n 12000 /proc/slabinfo", MAX_FILE);
        addRootFile(zip, "root/kernel_softirqs.txt", "cat /proc/softirqs", MAX_FILE);
        addRootFile(zip, "root/kernel_schedstat.txt", "cat /proc/schedstat", MAX_FILE);
        addRootFile(zip, "root/kernel_timer_list_head.txt", "head -n 12000 /proc/timer_list", MAX_FILE);
    }

    private static void addRootFile(ZipOutputStream zip, String path, String command, int limit) {
        byte[] data = runRoot(command, limit);
        if (data.length > 0) addText(zip, path, PrivacyFilter.redactText(new String(data, StandardCharsets.UTF_8)));
    }

    private static byte[] runRoot(String command, int limit) {
        Process process = null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            process = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            try (InputStream input = process.getInputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = input.read(buffer)) != -1 && out.size() < limit) {
                    int allowed = Math.min(n, limit - out.size());
                    if (allowed > 0) out.write(buffer, 0, allowed);
                }
            }
            final Process monitored = process;
            final java.util.concurrent.atomic.AtomicBoolean completed = new java.util.concurrent.atomic.AtomicBoolean(false);
            final java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean(false);
            Thread watchdog = new Thread(() -> {
                try {
                    Thread.sleep(10000);
                    if (!completed.get()) {
                        try {
                            monitored.exitValue();
                        } catch (IllegalThreadStateException active) {
                            timedOut.set(true);
                            monitored.destroy();
                        }
                    }
                } catch (InterruptedException ignored) { }
            }, "oasys-root-command-timeout");
            watchdog.setDaemon(true);
            watchdog.start();
            int exit = process.waitFor();
            completed.set(true);
            watchdog.interrupt();
            return !timedOut.get() && exit == 0 ? out.toByteArray() : new byte[0];
        } catch (Exception ignored) {
            if (process != null) process.destroy();
            return new byte[0];
        }
    }

    private static void appendFile(StringBuilder out, File file, String label, int limit) {
        byte[] data = readFile(file, limit);
        if (data.length == 0) return;
        out.append(label).append('=')
                .append(PrivacyFilter.renderBytes(data))
                .append('\n');
    }

    private static void addFile(ZipOutputStream zip, String source, String target, int limit) {
        byte[] data = readFile(new File(source), limit);
        if (data.length > 0) {
            addText(zip, target, PrivacyFilter.renderBytes(data));
        }
    }

    private static byte[] readFile(File file, int maxBytes) {
        if (file == null || maxBytes <= 0 || !file.isFile() || !file.canRead()) return new byte[0];
        try (InputStream input = new BufferedInputStream(new FileInputStream(file));
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            int n;
            while ((n = input.read(buffer)) != -1 && total < maxBytes) {
                int allowed = Math.min(n, maxBytes - total);
                output.write(buffer, 0, allowed);
                total += allowed;
            }
            return output.toByteArray();
        } catch (Exception ignored) { return new byte[0]; }
    }

    private static void addText(ZipOutputStream zip, String path, String value) {
        if (value == null || value.isEmpty()) return;
        try {
            byte[] data = value.getBytes(StandardCharsets.UTF_8);
            ZipEntry entry = new ZipEntry(path);
            zip.putNextEntry(entry);
            zip.write(data);
            zip.closeEntry();
        } catch (Exception ignored) { }
    }

    private static String sanitize(String path) {
        return path.replaceFirst("^/+", "").replace('/', '_').replaceAll("[^A-Za-z0-9._-]", "_");
    }
}