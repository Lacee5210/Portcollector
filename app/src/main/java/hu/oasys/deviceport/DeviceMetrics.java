package hu.oasys.deviceport;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

/** Lightweight live telemetry sampler. It reads kernel pseudo-files and Android battery state only. */
public final class DeviceMetrics {
    public int cpuPercent;
    public long ramTotalMb;
    public long ramUsedMb;
    public int ramPercent;
    public String gpuLoad = "N/A";
    public String cpuFrequency = "N/A";
    public String maxTemperature = "N/A";
    public String temperatureSource = "No thermal sensor exposed";
    public int batteryPercent = -1;
    public String batteryTemperature = "N/A";
    public String batteryVoltage = "N/A";
    public long storageTotalGb;
    public long storageFreeGb;
    public int storagePercent;
    public long networkRxBytes;
    public long networkTxBytes;
    public String uptime = "N/A";
    public String kernel = "N/A";

    private static long previousTotal;
    private static long previousIdle;

    private DeviceMetrics() { }

    public static DeviceMetrics sample(Context context) {
        DeviceMetrics result = new DeviceMetrics();
        result.readCpu();
        result.readMemory();
        result.readGpu();
        result.readThermal();
        result.readBattery(context);
        result.readStorage();
        result.readNetwork();
        result.readUptime();
        result.readKernel();
        return result;
    }

    private void readCpu() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/stat"))) {
            String[] fields = reader.readLine().trim().split("\\s+");
            if (fields.length < 5) return;
            long user = value(fields, 1);
            long nice = value(fields, 2);
            long system = value(fields, 3);
            long idle = value(fields, 4);
            long iowait = value(fields, 5);
            long irq = value(fields, 6);
            long softirq = value(fields, 7);
            long steal = value(fields, 8);
            long total = user + nice + system + idle + iowait + irq + softirq + steal;
            long idleAll = idle + iowait;
            if (previousTotal > 0 && total > previousTotal) {
                long deltaTotal = total - previousTotal;
                long deltaIdle = idleAll - previousIdle;
                cpuPercent = (int) Math.max(0, Math.min(100, (deltaTotal - deltaIdle) * 100 / deltaTotal));
            }
            previousTotal = total;
            previousIdle = idleAll;
        } catch (Exception ignored) { }
        long frequency = readLong("/sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq", -1);
        if (frequency < 0) frequency = readLong("/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_cur_freq", -1);
        if (frequency >= 0) cpuFrequency = String.format(Locale.US, "%.0f MHz", frequency / 1000.0);
    }

    private void readMemory() {
        long total = -1;
        long available = -1;
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("MemTotal:")) total = firstNumber(line);
                else if (line.startsWith("MemAvailable:")) available = firstNumber(line);
                if (total >= 0 && available >= 0) break;
            }
        } catch (Exception ignored) { }
        if (total > 0) {
            if (available < 0) available = readMemFallback();
            ramTotalMb = total / 1024;
            ramUsedMb = Math.max(0, total - Math.max(0, available)) / 1024;
            ramPercent = (int) Math.max(0, Math.min(100, (total - Math.max(0, available)) * 100 / total));
        }
    }

    private long readMemFallback() {
        long free = 0, buffers = 0, cached = 0;
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.startsWith("MemFree:")) free = firstNumber(line);
                else if (line.startsWith("Buffers:")) buffers = firstNumber(line);
                else if (line.startsWith("Cached:")) cached = firstNumber(line);
            }
        } catch (Exception ignored) { }
        return free + buffers + cached;
    }

    private void readGpu() {
        String[] direct = {
                "/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage",
                "/sys/class/kgsl/kgsl-3d0/gpu_busy",
                "/sys/devices/platform/13000000.mali/utilization",
                "/sys/class/devfreq/gpufreq/load",
                "/sys/class/devfreq/13000000.mali/load"
        };
        for (String path : direct) {
            String value = readText(path);
            if (!value.isEmpty() && value.matches("\\s*\\d+\\s*")) {
                gpuLoad = value.trim().replace("%", "") + "%";
                return;
            }
        }
        File devfreq = new File("/sys/class/devfreq");
        File[] entries = devfreq.listFiles();
        if (entries != null) {
            for (File entry : entries) {
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (!name.contains("gpu") && !name.contains("mali") && !name.contains("ged")) continue;
                for (String attr : new String[]{"load", "utilization", "gpu_busy_percentage"}) {
                    String value = readText(new File(entry, attr).getAbsolutePath());
                    if (value.matches("\\s*\\d+\\s*")) {
                        gpuLoad = value.trim() + "%";
                        return;
                    }
                }
            }
        }
    }

    private void readThermal() {
        File root = new File("/sys/class/thermal");
        File[] zones = root.listFiles((dir, name) -> name.startsWith("thermal_zone"));
        double highest = -1;
        String highestType = "";
        if (zones != null) {
            for (File zone : zones) {
                String type = readText(new File(zone, "type").getAbsolutePath());
                String raw = readText(new File(zone, "temp").getAbsolutePath());
                if (raw.isEmpty()) continue;
                try {
                    double temp = Double.parseDouble(raw.trim());
                    if (temp > 1000) temp /= 1000.0;
                    if (temp >= -10 && temp < 160 && temp > highest) {
                        highest = temp;
                        highestType = type.isEmpty() ? zone.getName() : type.trim();
                    }
                } catch (NumberFormatException ignored) { }
            }
        }
        if (highest >= 0) {
            maxTemperature = String.format(Locale.US, "%.1f °C", highest);
            temperatureSource = highestType;
        }
    }

    private void readBattery(Context context) {
        try {
            Intent battery = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (battery == null) return;
            int level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            if (level >= 0 && scale > 0) batteryPercent = Math.round(level * 100f / scale);
            int temp = battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1);
            if (temp >= 0) batteryTemperature = String.format(Locale.US, "%.1f °C", temp / 10.0);
            int voltage = battery.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1);
            if (voltage > 0) batteryVoltage = String.format(Locale.US, "%.2f V", voltage / 1000.0);
        } catch (Exception ignored) { }
    }

    private void readStorage() {
        try {
            StatFs stats = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long total = stats.getTotalBytes();
            long free = stats.getAvailableBytes();
            if (total > 0) {
                storageTotalGb = total / (1024L * 1024L * 1024L);
                storageFreeGb = free / (1024L * 1024L * 1024L);
                storagePercent = (int) Math.max(0, Math.min(100, (total - free) * 100 / total));
            }
        } catch (Exception ignored) { }
    }

    private void readNetwork() {
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/net/dev"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                int colon = line.indexOf(':');
                if (colon < 0) continue;
                String iface = line.substring(0, colon).trim();
                if (iface.equals("lo")) continue;
                String[] f = line.substring(colon + 1).trim().split("\\s+");
                if (f.length >= 9) {
                    networkRxBytes += parseLong(f[0]);
                    networkTxBytes += parseLong(f[8]);
                }
            }
        } catch (Exception ignored) { }
    }

    private void readUptime() {
        String[] fields = readText("/proc/uptime").split("\\s+");
        if (fields.length > 0) {
            try {
                long seconds = (long) Double.parseDouble(fields[0]);
                long days = seconds / 86400;
                long hours = (seconds % 86400) / 3600;
                long minutes = (seconds % 3600) / 60;
                uptime = days > 0 ? days + "d " + hours + "h " + minutes + "m" : hours + "h " + minutes + "m";
            } catch (Exception ignored) { }
        }
    }

    private void readKernel() {
        String version = readText("/proc/version");
        String[] fields = version.split("\\s+");
        if (fields.length > 2) {
            kernel = fields[2];
            return;
        }
        // Some Android 15 SELinux policies restrict /proc/version for ordinary apps.
        String fallback = System.getProperty("os.version");
        if (fallback != null && !fallback.trim().isEmpty()) kernel = fallback.trim();
    }

    private static long value(String[] fields, int index) {
        return index < fields.length ? parseLong(fields[index]) : 0;
    }

    private static long firstNumber(String text) {
        String[] parts = text.trim().split("\\s+");
        return parts.length > 1 ? parseLong(parts[1]) : -1;
    }

    private static long parseLong(String value) {
        try { return Long.parseLong(value.trim()); } catch (Exception ignored) { return 0; }
    }

    private static long readLong(String path, long fallback) {
        String raw = readText(path);
        if (raw.isEmpty()) return fallback;
        try { return Long.parseLong(raw.trim()); } catch (Exception ignored) { return fallback; }
    }

    public static String readText(String path) {
        return readText(new File(path));
    }

    private static String readText(File file) {
        if (file == null || !file.isFile() || !file.canRead()) return "";
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            StringBuilder result = new StringBuilder();
            char[] buffer = new char[2048];
            int n;
            while ((n = reader.read(buffer)) != -1 && result.length() < 65536) result.append(buffer, 0, n);
            return result.toString().trim();
        } catch (Exception ignored) { return ""; }
    }
}