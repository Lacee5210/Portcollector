package hu.oasys.deviceport;

import java.util.Locale;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Redaction helpers for hardware identifiers and accidentally exposed credentials. */
public final class PrivacyFilter {
    private static final Pattern MAC = Pattern.compile("(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b");
    private static final Pattern IMEI_LABEL = Pattern.compile("(?i)\\b(imei|meid)\\s*[:=\\- ]\\s*[a-z0-9-]{8,20}");
    private static final Pattern SERIAL_LABEL = Pattern.compile("(?i)\\b(serial(?:number|no)?|device[_ -]?id)\\s*[:=]\\s*[a-z0-9._-]{5,}");
    private static final Pattern SECRET_LINE = Pattern.compile("(?i).*(password|passwd|private.?key|access.?token|bearer|client.?secret|wifi.?psk).*");
    private static final Pattern PROPERTY = Pattern.compile("^\\[([^]]+)]\\s*:\\s*\\[(.*)]\\s*$");

    private PrivacyFilter() { }

    public static boolean isSensitiveName(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT).replace('_', '-');
        return n.contains("serial") || n.equals("ethaddr") || n.contains("mac")
                || n.contains("imei") || n.contains("meid")
                || n.contains("mac-address") || n.contains("local-mac")
                || n.contains("bluetooth-address") || n.contains("wifi-address")
                || n.contains("wlan-address") || n.equals("android-id")
                || n.contains("private-key") || n.contains("secret")
                || n.contains("password") || n.contains("token");
    }

    public static String redactText(String input) {
        if (input == null || input.isEmpty()) return input == null ? "" : input;
        StringBuilder out = new StringBuilder(input.length());
        String[] lines = input.split("\n", -1);
        for (String line : lines) {
            if (SECRET_LINE.matcher(line).matches()) {
                out.append("[REDACTED: sensitive configuration line]");
            } else {
                String safe = MAC.matcher(line).replaceAll("[REDACTED_MAC]");
                safe = IMEI_LABEL.matcher(safe).replaceAll("$1=[REDACTED]");
                safe = SERIAL_LABEL.matcher(safe).replaceAll("$1=[REDACTED]");
                out.append(safe);
            }
            out.append('\n');
        }
        return out.toString();
    }

    public static String redactProperties(String input) {
        if (input == null) return "";
        StringBuilder out = new StringBuilder(input.length());
        for (String line : input.split("\n")) {
            Matcher matcher = PROPERTY.matcher(line.trim());
            if (matcher.matches()) {
                String key = matcher.group(1);
                String normalized = key.toLowerCase(Locale.ROOT);
                if (isSensitiveName(key) || normalized.matches(".*(serial|imei|meid|mac|android_id|token|secret|password).*")) {
                    out.append('[').append(key).append("]: [[REDACTED]]\n");
                    continue;
                }
            }
            out.append(redactText(line)).append('\n');
        }
        return out.toString();
    }

    /**
     * Device Tree cell properties are binary big-endian values, even when
     * their bytes happen to form valid printable UTF-8. Match by property
     * basename so both FDT names and sysfs paths receive the same treatment.
     */
    public static boolean isBinaryDeviceTreeProperty(String propertyName) {
        if (propertyName == null) return false;
        String normalized = propertyName.toLowerCase(Locale.ROOT).trim();
        int separator = normalized.lastIndexOf('/');
        if (separator >= 0) normalized = normalized.substring(separator + 1);
        switch (normalized) {
            case "reg": case "ranges": case "dma-ranges":
            case "interrupts": case "interrupts-extended": case "interrupt-parent":
            case "interrupt-map": case "interrupt-map-mask":
            case "phandle": case "linux,phandle":
            case "#address-cells": case "#size-cells": case "#interrupt-cells":
            case "clock-frequency": case "clocks": case "resets": case "power-domains":
            case "iommus": case "iommu-map": case "msi-parent": case "msi-map":
            case "dmas": case "phys": case "interconnects": case "memory-region":
            case "operating-points-v2": case "cpu-idle-states":
                return true;
            default:
                break;
        }
        return normalized.matches("#[a-z0-9-]*-cells")
                || normalized.matches("pinctrl-[0-9]+")
                || normalized.endsWith("-gpios") || normalized.endsWith("-gpio")
                || normalized.endsWith("-supply") || normalized.endsWith("-clocks")
                || normalized.endsWith("-resets") || normalized.endsWith("-power-domains")
                || normalized.endsWith("-iommus") || normalized.endsWith("-dmas")
                || normalized.endsWith("-phys") || normalized.endsWith("-interconnects");
    }

    /**
     * Returns true only for valid UTF-8 text or NUL-terminated string lists.
     * NUL bytes are separators/terminators, not printable characters: treating
     * binary cell arrays as text corrupts addresses, IRQs, and DT register data.
     */
    public static boolean isPrintableText(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return false;
        int end = bytes.length;
        if (bytes[end - 1] == 0) end--; // one FDT string/string-list terminator
        if (end <= 0) return false;

        int start = 0;
        for (int i = 0; i <= end; i++) {
            if (i == end || bytes[i] == 0) {
                if (i == start) return false; // empty segments are characteristic of binary cells
                if (!isPrintableUtf8(bytes, start, i)) return false;
                start = i + 1;
            }
        }
        return true;
    }

    private static boolean isPrintableUtf8(byte[] bytes, int start, int end) {
        try {
            String value = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, start, end - start)).toString();
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                if (Character.isISOControl(ch) && ch != '\t' && ch != '\n' && ch != '\r') return false;
            }
            return true;
        } catch (CharacterCodingException ignored) {
            return false;
        }
    }

    /** Redact text values; binary payloads are rendered as exact byte-oriented hex. */
    public static String renderBytes(byte[] bytes) {
        return renderBytes(bytes, false);
    }

    /** Force hex when property semantics identify binary cells, regardless of UTF-8 appearance. */
    public static String renderBytes(byte[] bytes, boolean forceHex) {
        if (bytes == null || bytes.length == 0) return "";
        if (!forceHex && isPrintableText(bytes)) {
            return redactText(new String(bytes, StandardCharsets.UTF_8).replace('\0', '|')).trim();
        }
        StringBuilder out = new StringBuilder(4 + bytes.length * 2);
        out.append("hex:");
        for (byte value : bytes) out.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return out.toString();
    }
}