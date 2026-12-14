package hu.oasys.deviceport;

import android.content.Context;
import android.content.pm.FeatureInfo;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Read-only Android hardware/kernel collector. Fixed system paths only;
 * it never scans user storage and never reads raw block-device contents.
 */
public final class DeviceCollector {
    public interface ProgressListener { void onProgress(String message); }

    private static final int MAX_TEXT = 2 * 1024 * 1024;
    private static final int MAX_TREE_TOTAL = 16 * 1024 * 1024;
    private static final int MAX_TREE_FILE = 512 * 1024;
    private static final int MAX_FILES = 4000;
    private static final String[] TREE_ROOTS = {
            "/sys/firmware/devicetree/base",
            "/proc/device-tree"
    };

    private DeviceCollector() { }

    public static boolean isSuBinaryPresent() {
        String[] paths = {"/system/bin/su", "/system/xbin/su", "/sbin/su",
                "/system_ext/bin/su", "/vendor/bin/su", "/debug_ramdisk/su"};
        for (String path : paths) if (new File(path).exists()) return true;
        return false;
    }

    public static void collect(Context context, OutputStream destination, boolean tryRoot, ProgressListener listener) throws IOException {
        State state = new State(listener);
        try (ZipOutputStream zip = new ZipOutputStream(destination)) {
            state.progress("Android build és rendszeradatok gyűjtése…");
            addText(zip, state, "device/build_info.json", pretty(buildInfo(context)));
            String allProperties = commandText(new String[]{"getprop"}, MAX_TEXT);
            addText(zip, state, "device/system_properties.txt",
                    PrivacyFilter.redactProperties(allProperties));
            state.progress("Bootloader-, AVB- és tárhely-validációs adatok gyűjtése…");
            addText(zip, state, "boot_validation/android_boot_storage.json",
                    pretty(BootValidationCollector.collect(allProperties)));
            addText(zip, state, "00_report/fastboot_followup_hu.txt",
                    "A ZIP Android alatt elérhető runtime adatokat tartalmaz. A bootloader Fastboot állapotát külön kell lekérni host gépről.\\n"
                    + "Olvasási parancsok: python3 tools/collect-armor8-bootloader-state.py --output armor8-state-adb\\n"
                    + "A készülék kézi Fastboot módba helyezése után: python3 tools/collect-armor8-bootloader-state.py --output armor8-state-fastboot\\n"
                    + "Az összefűzött audit: python3 tools/audit-armor8-bootloader-state.py --input armor8-state-adb/armor8-bootloader-state.json --fastboot-input armor8-state-fastboot/armor8-bootloader-state.json --output armor8-bootloader-readiness.json\\n"
                    + "Útmutató: docs/ARMOR8_READ_ONLY_BOOT_PROBE_HU.md\\n"
                    + "Az APK szándékosan nem indít Fastboot módot és nem futtat Fastboot parancsokat.\\n");
            addText(zip, state, "device/available_features.json", pretty(features(context)));
            addText(zip, state, "hardware/sensors.json", pretty(sensors(context)));
            addText(zip, state, "hardware/cameras.json", pretty(cameras(context)));
            addText(zip, state, "hardware/display_storage.json", pretty(displayAndStorage(context)));

            state.progress("Kernel- és rendszerinformációk gyűjtése…");
            addSystemFile(zip, state, "/proc/version", "kernel/proc_version.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/cpuinfo", "kernel/proc_cpuinfo.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/meminfo", "kernel/proc_meminfo.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/partitions", "storage/proc_partitions.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/mounts", "storage/proc_mounts.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/filesystems", "kernel/proc_filesystems.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/cmdline", "kernel/proc_cmdline.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/bootconfig", "kernel/proc_bootconfig.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/proc/modules", "drivers/proc_modules.txt", true, MAX_TEXT);
            addSystemFile(zip, state, "/sys/devices/system/cpu/online", "hardware/cpu_online.txt", true, 65536);
            addSystemFile(zip, state, "/sys/devices/system/cpu/present", "hardware/cpu_present.txt", true, 65536);
            addSystemFile(zip, state, "/sys/devices/system/cpu/cpu0/cpufreq/scaling_available_frequencies", "hardware/cpu_frequencies.txt", true, 65536);
            addSystemFile(zip, state, "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq", "hardware/cpu_max_frequency.txt", true, 65536);
            addSystemFile(zip, state, "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq", "hardware/cpu_min_frequency.txt", true, 65536);

            boolean rootGranted = false;
            if (tryRoot) {
                state.progress("Root-hozzáférés ellenőrzése…");
                rootGranted = hasRootAccess();
                state.rootRequested = true;
                state.rootGranted = rootGranted;
            }

            state.progress("Device Tree és eszközbuszok feltérképezése…");
            collectDeviceTree(zip, state);
            collectBusSnapshots(zip, state);
            collectClassSnapshots(zip, state);
            collectVendorManifests(zip, state);
            DeviceInventoryCollector.collect(context, zip, rootGranted);
            state.notes.add("A kibővített CPU-topológia, input/video eszközök, sysfs buszok és modulmetaadatok leltára is bekerült.");
            addText(zip, state, "system/available_services.txt",
                    PrivacyFilter.redactText(commandText(new String[]{"sh", "-c",
                            "service list 2>/dev/null; dumpsys -l 2>/dev/null"}, MAX_TEXT)));

            if (rootGranted) {
                state.progress("Emelt jogosultságú, kizárólag olvasási diagnosztika…");
                collectRootOnly(zip, state);
            } else if (tryRoot) {
                state.notes.add("A root-hozzáférés nem volt elérhető vagy a felhasználó megtagadta; a rootot igénylő adatok kimaradtak.");
            } else {
                state.notes.add("Root-gyűjtés nem volt kérve; csak alkalmazásszintű hozzáféréssel olvasható adatok kerültek a ZIP-be.");
            }

            state.notes.add("A nyers boot/system/vendor/userdata partíciók tartalma nem kerül exportálásra.");
            state.notes.add("A nyers FDT-blob helyett a parserelt Device Tree property-k kerülnek mentésre; az egyedi azonosítónak tűnő property-k kiszűrésre kerülnek.");
            state.notes.add("A sysfs/procfs elérhetősége az Android-verziótól, gyártótól, SELinux-házirendtől és root-állapottól függ.");
            state.notes.add("A boot_validation/android_boot_storage.json célzottan rögzíti az Android által publikált boot/AVB/slot property-ket, a by-name partíciólistát, az MMC/eMMC és blokk-eszköz metaadatokat, valamint a hozzáférési korlátozásokat.");
            state.notes.add("A Fastboot getvar adatok nem érhetők el a futó Android APK-ból; a ZIP külön host-oldali, read-only Fastboot gyűjtési útmutatót tartalmaz.");
            state.notes.add("Az archívum helyben készül; a program nem használ internet-hozzáférést.");
            state.progress("Összegzés és ZIP lezárása…");
            addText(zip, state, "00_report/collection_report.txt", state.report());
            zip.finish();
        }
    }

    private static String pretty(JSONObject object) {
        try {
            return object.toString(2);
        } catch (org.json.JSONException ignored) {
            return object.toString();
        }
    }

    private static JSONObject buildInfo(Context context) {
        JSONObject o = new JSONObject();
        try {
            o.put("manufacturer", Build.MANUFACTURER);
            o.put("brand", Build.BRAND);
            o.put("model", Build.MODEL);
            o.put("device", Build.DEVICE);
            o.put("board", Build.BOARD);
            o.put("product", Build.PRODUCT);
            o.put("hardware", Build.HARDWARE);
            o.put("bootloader", Build.BOOTLOADER);
            o.put("display", Build.DISPLAY);
            o.put("fingerprint", Build.FINGERPRINT);
            o.put("host", Build.HOST);
            o.put("tags", Build.TAGS);
            o.put("type", Build.TYPE);
            o.put("supported_abis", new JSONArray(Arrays.asList(Build.SUPPORTED_ABIS)));
            o.put("cpu_cores", Runtime.getRuntime().availableProcessors());
            o.put("android_release", Build.VERSION.RELEASE);
            o.put("sdk_int", Build.VERSION.SDK_INT);
            o.put("incremental", Build.VERSION.INCREMENTAL);
            o.put("security_patch", Build.VERSION.SDK_INT >= 23 ? Build.VERSION.SECURITY_PATCH : "unknown");
            o.put("base_os", Build.VERSION.SDK_INT >= 23 ? Build.VERSION.BASE_OS : "unknown");
            o.put("app_version", context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName);
            o.put("collected_at", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(new Date()));
        } catch (Exception e) {
            try { o.put("metadata_error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return o;
    }

    private static JSONObject features(Context context) {
        JSONObject root = new JSONObject();
        JSONArray array = new JSONArray();
        try {
            FeatureInfo[] features = context.getPackageManager().getSystemAvailableFeatures();
            for (FeatureInfo feature : features) {
                JSONObject item = new JSONObject();
                item.put("name", feature.name == null ? "unnamed" : feature.name);
                item.put("version", feature.version);
                item.put("gles_version", feature.getGlEsVersion());
                array.put(item);
            }
            root.put("features", array);
        } catch (Exception e) {
            try { root.put("error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return root;
    }

    private static JSONObject sensors(Context context) {
        JSONObject root = new JSONObject();
        JSONArray array = new JSONArray();
        try {
            SensorManager manager = (SensorManager) context.getSystemService(Context.SENSOR_SERVICE);
            if (manager != null) {
                for (Sensor sensor : manager.getSensorList(Sensor.TYPE_ALL)) {
                    JSONObject item = new JSONObject();
                    item.put("name", sensor.getName());
                    item.put("vendor", sensor.getVendor());
                    item.put("type", sensor.getType());
                    item.put("version", sensor.getVersion());
                    item.put("resolution", sensor.getResolution());
                    item.put("maximum_range", sensor.getMaximumRange());
                    item.put("power_ma", sensor.getPower());
                    item.put("min_delay_us", sensor.getMinDelay());
                    item.put("wake_up", sensor.isWakeUpSensor());
                    array.put(item);
                }
            }
            root.put("sensors", array);
        } catch (Exception e) {
            try { root.put("error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return root;
    }

    private static JSONObject cameras(Context context) {
        JSONObject root = new JSONObject();
        JSONArray array = new JSONArray();
        try {
            CameraManager manager = (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            if (manager != null) {
                for (String id : manager.getCameraIdList()) {
                    try {
                        CameraCharacteristics c = manager.getCameraCharacteristics(id);
                        JSONObject item = new JSONObject();
                        item.put("camera_id", id);
                        item.put("hardware_level", c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL));
                        item.put("lens_facing", c.get(CameraCharacteristics.LENS_FACING));
                        item.put("flash_available", c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE));
                        item.put("sensor_orientation", c.get(CameraCharacteristics.SENSOR_ORIENTATION));
                        android.util.Size size = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
                        if (size != null) item.put("pixel_array", new JSONArray(Arrays.asList(size.getWidth(), size.getHeight())));
                        array.put(item);
                    } catch (SecurityException denied) {
                        root.put("camera_access", "A kamera-metaadatokhoz jogosultság szükséges; nem kértünk CAMERA engedélyt.");
                        break;
                    } catch (Exception ignored) { }
                }
            }
            root.put("cameras", array);
        } catch (Exception e) {
            try { root.put("error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return root;
    }

    private static JSONObject displayAndStorage(Context context) {
        JSONObject root = new JSONObject();
        try {
            DisplayMetrics metrics = new DisplayMetrics();
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null && wm.getDefaultDisplay() != null) wm.getDefaultDisplay().getRealMetrics(metrics);
            JSONObject display = new JSONObject();
            display.put("width_pixels", metrics.widthPixels);
            display.put("height_pixels", metrics.heightPixels);
            display.put("density", metrics.density);
            display.put("density_dpi", metrics.densityDpi);
            display.put("xdpi", metrics.xdpi);
            display.put("ydpi", metrics.ydpi);
            root.put("display", display);

            StatFs data = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            JSONObject storage = new JSONObject();
            storage.put("data_total_bytes", data.getTotalBytes());
            storage.put("data_available_bytes", data.getAvailableBytes());
            storage.put("block_size_bytes", data.getBlockSizeLong());
            root.put("data_filesystem", storage);
        } catch (Exception e) {
            try { root.put("error", e.getClass().getSimpleName()); } catch (Exception ignored) { }
        }
        return root;
    }

    private static void collectDeviceTree(ZipOutputStream zip, State state) throws IOException {
        int count = 0;
        int bytes = 0;
        Set<String> seen = new HashSet<>();
        for (String rootPath : TREE_ROOTS) {
            File root = new File(rootPath);
            if (!root.exists() || !root.isDirectory()) continue;
            String canonical;
            try { canonical = root.getCanonicalPath(); } catch (IOException e) { continue; }
            if (!seen.add(canonical)) continue;
            File canonicalRoot = new File(canonical);
            List<File> queue = new ArrayList<>();
            Set<String> visitedDirs = new HashSet<>();
            queue.add(canonicalRoot);
            for (int index = 0; index < queue.size() && count < MAX_FILES && bytes < MAX_TREE_TOTAL; index++) {
                File current = queue.get(index);
                String currentCanonical;
                try { currentCanonical = current.getCanonicalPath(); } catch (IOException e) { continue; }
                if (!visitedDirs.add(currentCanonical)) continue;
                File[] children = current.listFiles();
                if (children == null) continue;
                Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (File child : children) {
                    if (count >= MAX_FILES || bytes >= MAX_TREE_TOTAL) break;
                    if (PrivacyFilter.isSensitiveName(child.getName())) continue;
                    String childCanonical;
                    try { childCanonical = child.getCanonicalPath(); } catch (IOException e) { continue; }
                    if (!childCanonical.equals(canonical) && !childCanonical.startsWith(canonical + File.separator)) continue;
                    if (child.isDirectory()) {
                        queue.add(child);
                    } else if (child.isFile() && child.canRead()) {
                        byte[] data = readFile(child, Math.min(MAX_TREE_FILE, MAX_TREE_TOTAL - bytes));
                        if (data.length == 0) continue;
                        // Binary DT cells must bypass text redaction even if their bytes resemble UTF-8.
                        if (!PrivacyFilter.isBinaryDeviceTreeProperty(child.getName())
                                && PrivacyFilter.isPrintableText(data))
                            data = PrivacyFilter.redactText(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
                        String relative = childCanonical.substring(canonical.length()).replace(File.separatorChar, '/');
                        addBytes(zip, state, "device_tree/sysfs" + relative, data);
                        bytes += data.length;
                        count++;
                    }
                }
            }
        }

        byte[] fdt = readFile(new File("/sys/firmware/fdt"), 8 * 1024 * 1024);
        if (fdt.length > 0) {
            addText(zip, state, "device_tree/flattened_fdt.txt", DeviceTreeParser.parse(fdt));
        } else {
            state.notes.add("A /sys/firmware/fdt blob nem volt olvasható; csak a Device Tree-fából elérhető adatok szerepelnek.");
        }
    }

    private static void collectBusSnapshots(ZipOutputStream zip, State state) throws IOException {
        String[] buses = {"/sys/bus/platform/devices", "/sys/bus/platform/drivers",
                "/sys/bus/i2c/devices", "/sys/bus/spi/devices", "/sys/bus/usb/devices"};
        String[] attributes = {"uevent", "modalias", "name", "of_node/compatible", "of_node/status",
                "of_node/reg", "of_node/interrupts", "of_node/interrupt-parent",
                "of_node/clock-names", "driver/module/uevent"};
        for (String bus : buses) {
            File dir = new File(bus);
            File[] entries = dir.listFiles();
            if (entries == null) continue;
            Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder output = new StringBuilder();
            int taken = 0;
            for (File entry : entries) {
                if (taken++ >= 300) break;
                output.append("[").append(entry.getName()).append("]\n");
                try {
                    File driver = new File(entry, "driver");
                    if (driver.exists()) output.append("driver=").append(driver.getCanonicalFile().getName()).append('\n');
                } catch (IOException ignored) { }
                for (String attribute : attributes) {
                    byte[] value = readFile(new File(entry, attribute), 16384);
                    if (value.length == 0) continue;
                    boolean forceHex = PrivacyFilter.isBinaryDeviceTreeProperty(attribute);
                    output.append(attribute).append(": ")
                            .append(PrivacyFilter.renderBytes(value, forceHex))
                            .append('\n');
                }
                output.append('\n');
                if (output.length() > MAX_TEXT) break;
            }
            if (output.length() > 0) addText(zip, state, "drivers/bus_" + sanitize(bus) + ".txt", output.toString());
        }
    }

    private static void collectClassSnapshots(ZipOutputStream zip, State state) throws IOException {
        String[] classes = {"/sys/class/thermal", "/sys/class/devfreq", "/sys/class/power_supply",
                "/sys/class/mmc_host", "/sys/class/leds", "/sys/class/backlight",
                "/sys/class/gpio", "/sys/class/tty", "/sys/class/regulator",
                "/sys/class/block", "/sys/class/net"};
        String[] preferred = {"type", "temp", "mode", "name", "uevent", "modalias", "online",
                "scaling_cur_freq", "scaling_max_freq", "scaling_min_freq", "available_frequencies",
                "max_freq", "min_freq", "voltage_now", "current_now", "capacity", "status",
                "manufacturer", "model", "dev", "size", "removable", "ro"};
        for (String classPath : classes) {
            File dir = new File(classPath);
            File[] entries = dir.listFiles();
            if (entries == null) continue;
            Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            StringBuilder output = new StringBuilder();
            int count = 0;
            for (File entry : entries) {
                if (count++ >= 150) break;
                output.append("[").append(entry.getName()).append("]\n");
                for (String attr : preferred) {
                    byte[] value = readFile(new File(entry, attr), 8192);
                    if (value.length == 0) continue;
                    output.append(attr).append('=')
                            .append(PrivacyFilter.renderBytes(value))
                            .append('\n');
                }
                output.append('\n');
                if (output.length() > 512 * 1024) break;
            }
            if (output.length() > 0) addText(zip, state, "hardware/sys_class_" + sanitize(classPath) + ".txt", output.toString());
        }
    }

    private static void collectVendorManifests(ZipOutputStream zip, State state) throws IOException {
        String[] paths = {"/vendor/etc/vintf/manifest.xml", "/system/etc/vintf/manifest.xml",
                "/odm/etc/vintf/manifest.xml", "/vendor/manifest.xml",
                "/vendor/etc/ueventd.rc", "/odm/etc/ueventd.rc",
                "/vendor/etc/init", "/odm/etc/init", "/system/etc/init"};
        for (String path : paths) {
            File file = new File(path);
            if (file.isFile() && file.canRead()) {
                byte[] data = readFile(file, 1024 * 1024);
                if (data.length > 0) addText(zip, state, "vendor_config/" + sanitize(path) + ".txt",
                        PrivacyFilter.redactText(new String(data, StandardCharsets.UTF_8)));
            } else if (file.isDirectory()) {
                File[] files = file.listFiles();
                if (files == null) continue;
                Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                int n = 0;
                for (File child : files) {
                    if (n++ >= 100 || !child.isFile() || !child.canRead() || !child.getName().endsWith(".rc")) continue;
                    byte[] data = readFile(child, 256 * 1024);
                    if (data.length > 0) addText(zip, state, "vendor_config/" + sanitize(path) + "/" + child.getName(),
                            PrivacyFilter.redactText(new String(data, StandardCharsets.UTF_8)));
                }
            }
        }
    }

    private static void collectRootOnly(ZipOutputStream zip, State state) throws IOException {
        addRootText(zip, state, "root/kernel_iomem.txt", "cat /proc/iomem", MAX_TEXT);
        addRootText(zip, state, "root/kernel_interrupts.txt", "cat /proc/interrupts", MAX_TEXT);
        addRootText(zip, state, "root/kernel_kallsyms_head.txt", "head -n 20000 /proc/kallsyms", MAX_TEXT);
        addRootText(zip, state, "root/kernel_dmesg.txt", "dmesg", 3 * 1024 * 1024);
        addRootBinary(zip, state, "root/kernel_config.gz", "cat /proc/config.gz", 4 * 1024 * 1024);
        addRootText(zip, state, "root/proc_modules.txt", "cat /proc/modules", MAX_TEXT);
        addRootText(zip, state, "root/sys_module_inventory.txt",
                "for d in /sys/module/*; do [ -e \"$d\" ] || continue; echo \"[$d]\"; "
                        + "for a in initstate refcnt coresize taint srcversion; do "
                        + "if [ -r \"$d/$a\" ]; then echo \"## $a\"; cat \"$d/$a\"; fi; done; done", MAX_TEXT);
        addRootText(zip, state, "root/block_device_names.txt",
                "ls -la /dev/block 2>/dev/null; ls -la /dev/block/by-name 2>/dev/null; "
                        + "for d in /dev/block/platform/*/by-name; do [ -e \"$d\" ] && ls -la \"$d\"; done", MAX_TEXT);
        addRootText(zip, state, "root/storage_validation_snapshot.txt",
                "for d in /sys/block/*; do [ -e \\"$d\\" ] || continue; echo \\"[$d]\\";
                "
                        + "for a in dev size ro removable device/type device/name queue/logical_block_size queue/physical_block_size; do "
                        + "if [ -r \\"$d/$a\\" ]; then echo \\"## $a\\"; cat \\"$d/$a\\"; fi; done; "
                        + "for p in \\"$d\\"/*; do [ -r \\"$p/partition\\" ] || continue; "
                        + "echo \\"[PARTITION ${p##*/}]\\"; for a in partition dev size ro; do "
                        + "if [ -r \\"$p/$a\\" ]; then echo \\"## $a\\"; cat \\"$p/$a\\"; fi; done; done; done; "
                        + "for d in /sys/bus/mmc/devices/*; do [ -e \\"$d\\" ] || continue; echo \\"[MMC ${d##*/}]\\"; "
                        + "for a in type name manfid oemid prv rev date fwrev hwrev erase_size preferred_erase_size ocr dsr scr ssr raw_rpmb_size_mult enhanced_area_size rel_sectors; do "
                        + "if [ -r \\"$d/$a\\" ]; then echo \\"## $a\\"; cat \\"$d/$a\\"; fi; done; done; "
                        + "exit 0", MAX_TEXT);
        addRootText(zip, state, "root/kernel_module_locations.txt",
                "for d in /vendor/lib/modules /vendor_dlkm/lib/modules /system/lib/modules /lib/modules; do "
                        + "if [ -d \"$d\" ]; then echo \"[$d]\"; ls -laR \"$d\" 2>/dev/null; fi; done", MAX_TEXT);

        String[] buses = {"/sys/bus/platform/devices", "/sys/bus/i2c/devices",
                "/sys/bus/spi/devices", "/sys/bus/usb/devices", "/sys/bus/mmc/devices",
                "/sys/bus/pci/devices", "/sys/bus/mipi-dsi/devices"};
        for (String bus : buses) {
            String command = "for d in " + bus + "/*; do [ -e \"$d\" ] || continue; "
                    + "echo \"[$d]\"; "
                    + "if [ -L \"$d/driver\" ]; then echo -n 'driver='; readlink \"$d/driver\"; fi; "
                    + "for a in uevent modalias name of_node/compatible of_node/status of_node/reg "
                    + "of_node/interrupts of_node/interrupt-parent of_node/clock-names; do "
                    + "if [ -r \"$d/$a\" ]; then case \"$a\" in "
                    + "of_node/reg|of_node/interrupts|of_node/interrupt-parent) "
                    + "echo \"## $a (hex)\"; od -An -v -tx1 \"$d/$a\" 2>/dev/null ;; "
                    + "*) echo \"## $a\"; cat \"$d/$a\" ;; esac; fi; done; done";
            addRootText(zip, state, "root/sysfs_" + sanitize(bus) + ".txt", command, MAX_TEXT);
        }
        addRootFdt(zip, state);

        String[] debugPaths = {"/sys/kernel/debug/pinctrl", "/sys/kernel/debug/gpio",
                "/sys/kernel/debug/clk", "/sys/kernel/debug/regulator", "/sys/kernel/debug/dma_buf"};
        for (String path : debugPaths) {
            File f = new File(path);
            if (f.isFile() && f.canRead()) {
                addSystemFile(zip, state, path, "root/debug_" + sanitize(path) + ".txt", true, 512 * 1024);
            } else if (f.isDirectory()) {
                File[] children = f.listFiles();
                if (children == null) continue;
                StringBuilder data = new StringBuilder();
                Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                for (int i = 0; i < Math.min(children.length, 80); i++) {
                    if (!children[i].isFile()) continue;
                    byte[] value = readFile(children[i], 128 * 1024);
                    if (value.length > 0) data.append("## ").append(children[i].getName()).append('\n')
                            .append(PrivacyFilter.redactText(new String(value, StandardCharsets.UTF_8))).append('\n');
                }
                if (data.length() > 0) addText(zip, state, "root/debug_" + sanitize(path) + ".txt", data.toString());
            }
        }
    }

    private static void addRootFdt(ZipOutputStream zip, State state) throws IOException {
        CommandResult result = run(new String[]{"su", "-c", "cat /sys/firmware/fdt"}, 8 * 1024 * 1024, 10000);
        if (result != null && result.exitCode == 0 && result.output.length > 0)
            addText(zip, state, "device_tree/root_parsed_fdt.txt", DeviceTreeParser.parse(result.output));
    }

    private static void addRootText(ZipOutputStream zip, State state, String name, String command, int max) throws IOException {
        CommandResult result = run(new String[]{"su", "-c", command}, max, 10000);
        if (result != null && result.exitCode == 0 && result.output.length > 0)
            addText(zip, state, name, PrivacyFilter.redactText(new String(result.output, StandardCharsets.UTF_8)));
        else state.notes.add("Root-adat nem volt olvasható: " + name);
    }

    private static void addRootBinary(ZipOutputStream zip, State state, String name, String command, int max) throws IOException {
        CommandResult result = run(new String[]{"su", "-c", command}, max, 10000);
        if (result != null && result.exitCode == 0 && result.output.length > 0) addBytes(zip, state, name, result.output);
        else state.notes.add("Root-adat nem volt olvasható: " + name);
    }

    private static boolean hasRootAccess() {
        CommandResult result = run(new String[]{"su", "-c", "id -u"}, 4096, 30000);
        return result != null && result.exitCode == 0
                && "0".equals(new String(result.output, StandardCharsets.UTF_8).trim());
    }

    private static void addSystemFile(ZipOutputStream zip, State state, String source, String target,
                                      boolean text, int limit) throws IOException {
        byte[] data = readFile(new File(source), limit);
        if (data.length == 0) {
            state.notes.add("Nem elérhető: " + source);
            return;
        }
        if (text) data = PrivacyFilter.redactText(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        addBytes(zip, state, target, data);
    }

    private static String commandText(String[] command, int max) {
        CommandResult result = run(command, max, 7000);
        return result == null ? "" : new String(result.output, StandardCharsets.UTF_8);
    }

    private static CommandResult run(String[] command, int maxBytes, long timeoutMs) {
        Process process = null;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            final InputStream stream = process.getInputStream();
            final ByteArrayOutputStream destination = output;
            final int limit = maxBytes;
            Thread reader = new Thread(() -> {
                byte[] buffer = new byte[8192];
                int total = 0;
                try (InputStream in = stream) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        int allowed = Math.min(read, Math.max(0, limit - total));
                        if (allowed > 0) destination.write(buffer, 0, allowed);
                        total += read;
                    }
                } catch (IOException ignored) { }
            }, "deviceport-command-reader");
            reader.setDaemon(true);
            reader.start();
            final Process monitored = process;
            final java.util.concurrent.atomic.AtomicBoolean completed = new java.util.concurrent.atomic.AtomicBoolean(false);
            final java.util.concurrent.atomic.AtomicBoolean timedOut = new java.util.concurrent.atomic.AtomicBoolean(false);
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
            }, "deviceport-command-timeout");
            watchdog.setDaemon(true);
            watchdog.start();

            int exit = process.waitFor();
            completed.set(true);
            watchdog.interrupt();
            reader.join(1500);
            return new CommandResult(timedOut.get() ? -1 : exit, output.toByteArray());
        } catch (Exception ignored) {
            if (process != null) process.destroy();
            return null;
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
        } catch (IOException ignored) {
            return new byte[0];
        }
    }

    private static void addText(ZipOutputStream zip, State state, String name, String text) throws IOException {
        addBytes(zip, state, name, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void addBytes(ZipOutputStream zip, State state, String name, byte[] data) throws IOException {
        if (data == null || data.length == 0) return;
        ZipEntry entry = new ZipEntry(name.replace('\\', '/'));
        zip.putNextEntry(entry);
        zip.write(data);
        zip.closeEntry();
        state.files.add(name + " (" + data.length + " bytes)");
    }

    private static String sanitize(String path) {
        return path.replaceFirst("^/+", "").replace('/', '_').replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private static final class CommandResult {
        final int exitCode;
        final byte[] output;
        CommandResult(int exitCode, byte[] output) { this.exitCode = exitCode; this.output = output; }
    }

    private static final class State {
        final List<String> files = new ArrayList<>();
        final List<String> notes = new ArrayList<>();
        final ProgressListener listener;
        boolean rootRequested;
        boolean rootGranted;

        State(ProgressListener listener) { this.listener = listener; }

        void progress(String message) { if (listener != null) listener.onProgress(message); }

        String report() {
            StringBuilder out = new StringBuilder();
            out.append("DevicePort Collector – gyűjtési jelentés\n");
            out.append("Root próbálva: ").append(rootRequested).append('\n');
            out.append("Root hozzáférés: ").append(rootGranted ? "engedélyezve" : "nem használt / nem elérhető").append('\n');
            out.append("Létrehozott bejegyzések: ").append(files.size()).append("\n\n");
            out.append("Létrehozott fájlok:\n");
            for (String file : files) out.append(" - ").append(file).append('\n');
            out.append("\nKihagyások és korlátozások:\n");
            for (String note : notes) out.append(" - ").append(note).append('\n');
            out.append("\nBiztonsági korlátozások:\n");
            out.append(" - Nincs hálózati feltöltés vagy INTERNET permission.\n");
            out.append(" - Nincs nyers partíció- vagy userdata-olvasás.\n");
            out.append(" - Nincs partícióírás, mount, remount vagy debugfs-csatolás.\n");
            out.append(" - A root parancsok kizárólag rögzített, olvasási célú lekérdezések.\n");
            out.append(" - A sorozatszám/MAC/IMEI és jelszó-/kulcsminták redakciója alkalmazásoldali.\n");
            return PrivacyFilter.redactText(out.toString());
        }
    }
}