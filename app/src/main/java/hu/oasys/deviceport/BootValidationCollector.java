package hu.oasys.deviceport;

import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Read-only evidence collector for Android bootloader/AVB and storage validation.
 * It reads metadata only and never opens a block device for raw content.
 */
public final class BootValidationCollector {
    private static final Pattern GETPROP_LINE =
            Pattern.compile("^\\[([^]]+)]\\s*:\\s*\\[(.*)]\\s*$");
    private static final int MAX_ATTRIBUTE_BYTES = 16 * 1024;

    private static final String[] PROPERTY_ALLOWLIST = {
            "ro.product.device",
            "ro.product.board",
            "ro.board.platform",
            "ro.boot.hardware",
            "ro.boot.hardware.sku",
            "ro.boot.bootloader",
            "ro.boot.verifiedbootstate",
            "ro.boot.flash.locked",
            "ro.boot.vbmeta.device_state",
            "ro.boot.avb_version",
            "ro.boot.vbmeta.avb_version",
            "ro.boot.vbmeta.digest",
            "ro.boot.slot_suffix",
            "ro.boot.slot",
            "ro.boot.slot_count",
            "ro.build.ab_update",
            "ro.virtual_ab.enabled",
            "ro.virtual_ab.retrofit",
            "ro.boot.dynamic_partitions",
            "ro.boot.boot_devices",
            "ro.boot.super_partition",
            "ro.boot.veritymode",
            "ro.bootmode"
    };

    private BootValidationCollector() { }

    /** Parse only explicitly allowlisted getprop keys. */
    public static Map<String, String> selectWhitelistedProperties(String getpropOutput) {
        Map<String, String> parsed = new LinkedHashMap<>();
        if (getpropOutput == null || getpropOutput.isEmpty()) return parsed;

        for (String line : getpropOutput.split("\\n")) {
            Matcher matcher = GETPROP_LINE.matcher(line.trim());
            if (!matcher.matches()) continue;

            String key = matcher.group(1);
            if (!isWhitelistedProperty(key)) continue;

            String value = matcher.group(2);
            if (value == null || value.trim().isEmpty()) continue;
            parsed.put(key, PrivacyFilter.redactText(value.trim()).trim());
        }
        return parsed;
    }

    public static boolean isWhitelistedProperty(String key) {
        if (key == null) return false;
        for (String allowed : PROPERTY_ALLOWLIST) {
            if (allowed.equals(key)) return true;
        }
        return false;
    }

    public static JSONObject collect(String getpropOutput) {
        JSONObject root = new JSONObject();
        JSONObject identity = new JSONObject();
        JSONObject properties = new JSONObject();
        JSONObject slotEvidence = new JSONObject();

        try {
            root.put("schema_version", 1);
            root.put("source", "running_android_application");
            root.put("collection_scope", "read_only_runtime_metadata_and_partition_inventory");

            identity.put("manufacturer", Build.MANUFACTURER);
            identity.put("brand", Build.BRAND);
            identity.put("model", Build.MODEL);
            identity.put("device", Build.DEVICE);
            identity.put("board", Build.BOARD);
            identity.put("product", Build.PRODUCT);
            identity.put("hardware", Build.HARDWARE);
            identity.put("bootloader_build_field", Build.BOOTLOADER);
            identity.put("android_release", Build.VERSION.RELEASE);
            identity.put("sdk_int", Build.VERSION.SDK_INT);
            identity.put("fingerprint", Build.FINGERPRINT);
            root.put("device_identity", identity);

            Map<String, String> selected = selectWhitelistedProperties(getpropOutput);
            for (String key : PROPERTY_ALLOWLIST) {
                JSONObject item = new JSONObject();
                String value = selected.get(key);
                if (value == null) {
                    item.put("status", "not_exposed_or_not_readable");
                } else {
                    item.put("status", "available");
                    item.put("value", value);
                }
                properties.put(key, item);
            }
            root.put("allowlisted_android_properties", properties);

            for (String key : new String[]{
                    "ro.boot.slot_suffix", "ro.boot.slot", "ro.boot.slot_count",
                    "ro.build.ab_update", "ro.virtual_ab.enabled", "ro.virtual_ab.retrofit",
                    "ro.boot.dynamic_partitions"}) {
                JSONObject item = properties.optJSONObject(key);
                slotEvidence.put(key, item == null ? JSONObject.NULL : item);
            }
            slotEvidence.put("assessment",
                    "runtime_property_evidence_only; confirm with Fastboot has-slot and slot-count variables");
            root.put("slot_evidence", slotEvidence);

            root.put("partition_name_directories", collectDirectories(new String[]{
                    "/dev/block/by-name",
                    "/dev/block/platform/bootdevice/by-name"
            }));

            root.put("block_devices", collectBlockDevices());
            root.put("mmc_devices", collectMmcDevices());
            root.put("bootconfig", readTextEvidence("/proc/bootconfig", 256 * 1024));
            root.put("boot_command_line", readTextEvidence("/proc/cmdline", 256 * 1024));
            root.put("fastboot_evidence", fastbootLimitation());
            root.put("safety", safetyContract());
            root.put("limitations", limitations());
        } catch (Exception e) {
            try { root.put("collector_error", e.getClass().getSimpleName()); }
            catch (Exception ignored) { }
        }
        return root;
    }

    private static JSONArray collectDirectories(String[] paths) {
        JSONArray result = new JSONArray();
        for (String path : paths) {
            File directory = new File(path);
            JSONObject item = new JSONObject();
            try {
                item.put("path", path);
                item.put("exists", directory.exists());
                item.put("is_directory", directory.isDirectory());

                if (!directory.exists()) {
                    item.put("status", "not_present_or_not_published");
                } else if (!directory.isDirectory()) {
                    item.put("status", "not_a_directory");
                } else if (!directory.canRead()) {
                    item.put("status", "access_denied");
                } else {
                    File[] entries = directory.listFiles();
                    if (entries == null) {
                        item.put("status", "listing_denied_or_failed");
                    } else {
                        Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                        JSONArray names = new JSONArray();
                        for (File entry : entries) {
                            JSONObject child = new JSONObject();
                            child.put("name", PrivacyFilter.redactText(entry.getName()).trim());
                            child.put("directory", entry.isDirectory());
                            child.put("readable", entry.canRead());
                            try {
                                String target = entry.getCanonicalPath();
                                if (!target.equals(entry.getAbsolutePath())) {
                                    child.put("resolved_target", target);
                                }
                            } catch (Exception ignored) { }
                            names.put(child);
                            if (names.length() >= 512) break;
                        }
                        item.put("status", "readable");
                        item.put("entry_count", entries.length);
                        item.put("entries_truncated", entries.length > names.length());
                        item.put("entries", names);
                    }
                }
            } catch (Exception e) {
                try {
                    item.put("status", "read_error");
                    item.put("error", e.getClass().getSimpleName());
                } catch (Exception ignored) { }
            }
            result.put(item);
        }
        return result;
    }

    private static JSONArray collectBlockDevices() {
        JSONArray result = new JSONArray();
        File root = new File("/sys/block");
        File[] entries = root.listFiles();

        if (entries == null) {
            JSONObject unavailable = new JSONObject();
            try {
                unavailable.put("path", root.getAbsolutePath());
                unavailable.put("status",
                        root.exists() ? "access_denied_or_listing_failed" : "not_published");
            } catch (Exception ignored) { }
            result.put(unavailable);
            return result;
        }

        Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        String[] attributes = {
                "dev", "size", "ro", "removable", "device/type", "device/name",
                "queue/logical_block_size", "queue/physical_block_size",
                "queue/rotational", "queue/discard_granularity", "queue/optimal_io_size"
        };

        for (File entry : entries) {
            JSONObject device = new JSONObject();
            try {
                device.put("name", entry.getName());
                device.put("attributes", readAttributes(entry, attributes));
                device.put("holders", listNames(new File(entry, "holders")));
                device.put("slaves", listNames(new File(entry, "slaves")));
                device.put("partitions", collectPartitions(entry));
                result.put(device);
            } catch (Exception ignored) { }
        }
        return result;
    }

    private static JSONArray collectPartitions(File blockDevice) {
        JSONArray result = new JSONArray();
        File[] children = blockDevice.listFiles();
        if (children == null) return result;

        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) {
            if (!child.isDirectory() || !new File(child, "partition").isFile()) continue;

            JSONObject partition = new JSONObject();
            try {
                partition.put("name", child.getName());
                partition.put("attributes", readAttributes(child,
                        new String[]{"partition", "dev", "size", "ro"}));
                result.put(partition);
                if (result.length() >= 256) break;
            } catch (Exception ignored) { }
        }
        return result;
    }

    private static JSONArray collectMmcDevices() {
        JSONArray result = new JSONArray();
        File root = new File("/sys/bus/mmc/devices");
        File[] entries = root.listFiles();

        if (entries == null) {
            JSONObject unavailable = new JSONObject();
            try {
                unavailable.put("path", root.getAbsolutePath());
                unavailable.put("status",
                        root.exists() ? "access_denied_or_listing_failed" : "not_published");
            } catch (Exception ignored) { }
            result.put(unavailable);
            return result;
        }

        Arrays.sort(entries, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        // CID and per-device serial identifiers are intentionally excluded.
        String[] attributes = {
                "type", "name", "manfid", "oemid", "prv", "rev", "date",
                "fwrev", "hwrev", "erase_size", "preferred_erase_size",
                "ocr", "dsr", "scr", "ssr", "raw_rpmb_size_mult",
                "enhanced_area_offset", "enhanced_area_size", "rel_sectors"
        };

        for (File entry : entries) {
            JSONObject device = new JSONObject();
            try {
                device.put("name", entry.getName());
                device.put("attributes", readAttributes(entry, attributes));
                result.put(device);
            } catch (Exception ignored) { }
        }
        return result;
    }

    private static JSONObject readAttributes(File root, String[] attributes) {
        JSONObject result = new JSONObject();
        for (String attribute : attributes) {
            File file = new File(root, attribute);
            if (!file.exists()) continue;

            if (!file.isFile() || !file.canRead()) {
                try {
                    result.put(attribute, new JSONObject().put("status", "access_denied"));
                } catch (Exception ignored) { }
                continue;
            }

            String value = readSmallText(file);
            try {
                JSONObject field = new JSONObject();
                if (value == null) {
                    field.put("status", "read_failed_or_empty");
                } else {
                    field.put("status", "available");
                    field.put("value", PrivacyFilter.redactText(value).trim());
                }
                result.put(attribute, field);
            } catch (Exception ignored) { }
        }
        return result;
    }

    private static JSONArray listNames(File directory) {
        JSONArray values = new JSONArray();
        if (!directory.exists()) return values;

        File[] children = directory.listFiles();
        if (children == null) return values;
        Arrays.sort(children, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File child : children) values.put(child.getName());
        return values;
    }

    private static JSONObject readTextEvidence(String path, int maxBytes) {
        JSONObject result = new JSONObject();
        File file = new File(path);
        try {
            result.put("path", path);
            if (!file.exists()) {
                result.put("status", "not_published");
            } else if (!file.isFile() || !file.canRead()) {
                result.put("status", "access_denied");
            } else {
                String value = readSmallText(file, maxBytes);
                if (value == null) {
                    result.put("status", "read_failed_or_empty");
                } else {
                    result.put("status", "available");
                    result.put("content", PrivacyFilter.redactText(value));
                }
            }
        } catch (Exception e) {
            try {
                result.put("status", "read_error");
                result.put("error", e.getClass().getSimpleName());
            } catch (Exception ignored) { }
        }
        return result;
    }

    private static String readSmallText(File file) {
        return readSmallText(file, MAX_ATTRIBUTE_BYTES);
    }

    private static String readSmallText(File file, int maxBytes) {
        if (file == null || maxBytes <= 0 || !file.isFile() || !file.canRead()) return null;

        try (FileInputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[maxBytes];
            int total = 0;
            int n;
            while (total < buffer.length
                    && (n = input.read(buffer, total, buffer.length - total)) > 0) {
                total += n;
            }
            if (total == 0) return null;
            return new String(buffer, 0, total, StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            return null;
        }
    }

    public static String fastbootEvidenceStatus() {
        return "not_available_from_running_android_app";
    }

    private static JSONObject fastbootLimitation() throws Exception {
        JSONObject result = new JSONObject();
        result.put("status", fastbootEvidenceStatus());
        result.put("reason",
                "Fastboot getvar responses are available only while the device is in bootloader Fastboot mode and connected to a host.");
        result.put("requires_separate_host_capture", true);

        JSONArray required = new JSONArray();
        for (String key : new String[]{
                "product", "unlocked", "secure", "is-userspace", "current-slot", "slot-count",
                "has-slot:boot", "has-slot:system", "has-slot:vendor", "has-slot:recovery",
                "partition-size:boot", "partition-size:recovery", "partition-size:dtbo",
                "partition-size:vbmeta", "partition-size:super", "partition-type:boot",
                "partition-type:recovery", "partition-type:super", "version-bootloader"}) {
            required.put(key);
        }
        result.put("required_getvars", required);
        result.put("host_tool", "tools/collect-armor8-bootloader-state.py");
        result.put("host_audit_tool", "tools/audit-armor8-bootloader-state.py");
        result.put("instructions", "docs/ARMOR8_READ_ONLY_BOOT_PROBE_HU.md");
        return result;
    }

    private static JSONObject safetyContract() throws Exception {
        JSONObject result = new JSONObject();
        result.put("raw_block_device_reads", false);
        result.put("partition_writes", false);
        result.put("mount_or_remount", false);
        result.put("fastboot_commands", false);
        result.put("reboot_or_unlock_commands", false);
        result.put("unit_specific_mmc_cid_serial", false);
        return result;
    }

    private static JSONArray limitations() {
        JSONArray result = new JSONArray();
        result.put("Android system properties are runtime hints and do not replace bootloader Fastboot getvar evidence.");
        result.put("An inaccessible or unlisted by-name directory is reported as unavailable, not as proof that partitions do not exist.");
        result.put("The app cannot inspect the bootloader's current Fastboot variables while Android is running.");
        result.put("MMC CID and per-device serial identifiers are intentionally excluded.");
        result.put("No raw block-device content is read.");
        return result;
    }
}
