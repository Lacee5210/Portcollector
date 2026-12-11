package hu.oasys.deviceport;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/** Small, bounds-checked reader for the flattened device-tree (FDT) format. */
public final class DeviceTreeParser {
    private static final int FDT_MAGIC = 0xd00dfeed;
    private static final int FDT_BEGIN_NODE = 1;
    private static final int FDT_END_NODE = 2;
    private static final int FDT_PROP = 3;
    private static final int FDT_NOP = 4;
    private static final int FDT_END = 9;
    private static final int MAX_OUTPUT = 8 * 1024 * 1024;

    private DeviceTreeParser() { }

    public static String parse(byte[] blob) {
        if (blob == null || blob.length < 40) return "FDT unavailable: blob is missing or shorter than the FDT header.\n";
        ByteBuffer b = ByteBuffer.wrap(blob).order(ByteOrder.BIG_ENDIAN);
        if (b.getInt(0) != FDT_MAGIC) return "FDT unavailable: invalid magic.\n";
        int total = b.getInt(4);
        int structOffset = b.getInt(8);
        int stringsOffset = b.getInt(12);
        int stringsSize = b.getInt(32);
        int structSize = b.getInt(36);
        if (total < 40 || total > blob.length || !range(structOffset, structSize, total)
                || !range(stringsOffset, stringsSize, total)) {
            return "FDT unavailable: invalid header ranges.\n";
        }

        StringBuilder out = new StringBuilder(Math.min(total, 65536));
        Deque<String> nodes = new ArrayDeque<>();
        int p = structOffset;
        int end = structOffset + structSize;
        int properties = 0;
        int nodesSeen = 0;
        try {
            while (p + 4 <= end && out.length() < MAX_OUTPUT) {
                int token = b.getInt(p);
                p += 4;
                if (token == FDT_BEGIN_NODE) {
                    int nul = findZero(blob, p, end);
                    if (nul < 0) break;
                    String name = new String(blob, p, nul - p, StandardCharsets.UTF_8);
                    nodes.push(name);
                    nodesSeen++;
                    p = align4(nul + 1);
                    continue;
                }
                if (token == FDT_END_NODE) {
                    if (!nodes.isEmpty()) nodes.pop();
                    continue;
                }
                if (token == FDT_PROP) {
                    if (p + 8 > end) break;
                    int length = b.getInt(p);
                    int nameOffset = b.getInt(p + 4);
                    p += 8;
                    if (length < 0 || p + (long) length > end || nameOffset < 0 || nameOffset >= stringsSize) break;
                    int nameStart = stringsOffset + nameOffset;
                    int nameEnd = findZero(blob, nameStart, stringsOffset + stringsSize);
                    if (nameEnd < 0) break;
                    String prop = new String(blob, nameStart, nameEnd - nameStart, StandardCharsets.UTF_8);
                    byte[] value = new byte[length];
                    System.arraycopy(blob, p, value, 0, length);
                    p = align4(p + length);
                    if (PrivacyFilter.isSensitiveName(prop)) continue;

                    out.append(buildPath(nodes)).append('/').append(prop).append(" = ")
                            .append(renderValue(prop, value)).append('\n');
                    properties++;
                    continue;
                }
                if (token == FDT_NOP) continue;
                if (token == FDT_END) break;
                break;
            }
        } catch (RuntimeException ignored) {
            out.append("# Parser stopped at a malformed FDT token.\n");
        }
        out.insert(0, "# Parsed FDT structure; raw blob intentionally omitted.\n"
                + "# nodes=" + nodesSeen + " properties=" + properties + "\n"
                + "# Identity-like properties (serial/MAC/IMEI/keys) are omitted.\n");
        if (out.length() >= MAX_OUTPUT) out.append("\n# Output truncated at safety limit.\n");
        return PrivacyFilter.redactText(out.toString());
    }

    private static boolean range(int offset, int size, int total) {
        return offset >= 0 && size >= 0 && offset <= total && (long) offset + size <= total;
    }

    private static int findZero(byte[] data, int start, int end) {
        for (int i = Math.max(0, start); i < Math.min(end, data.length); i++) if (data[i] == 0) return i;
        return -1;
    }

    private static int align4(int value) { return (value + 3) & ~3; }

    private static String buildPath(Deque<String> nodes) {
        if (nodes.isEmpty()) return "/";
        StringBuilder result = new StringBuilder();
        Object[] parts = nodes.toArray();
        for (int i = parts.length - 1; i >= 0; i--) {
            String name = String.valueOf(parts[i]);
            if (!name.isEmpty()) result.append('/').append(name);
        }
        return result.length() == 0 ? "/" : result.toString();
    }

    private static String renderValue(String propertyName, byte[] value) {
        if (value.length == 0) return "<empty>";
        if (!PrivacyFilter.isBinaryDeviceTreeProperty(propertyName) && PrivacyFilter.isPrintableText(value)) {
            String text = new String(value, StandardCharsets.UTF_8).replace('\0', '|').trim();
            if (text.length() > 4096) text = text.substring(0, 4096) + "...";
            return '"' + PrivacyFilter.redactText(text).replace("\n", "") + '"';
        }
        // Keep binary cells intact. 64 KiB is well above normal DT register,
        // IRQ and reserved-memory properties while bounding pathological blobs.
        int count = Math.min(value.length, 64 * 1024);
        StringBuilder hex = new StringBuilder("hex:");
        for (int i = 0; i < count; i++) hex.append(String.format(Locale.ROOT, "%02x", value[i] & 0xff));
        if (count < value.length) hex.append("...<truncated ").append(value.length - count).append(" bytes>");
        return hex.toString();
    }
}