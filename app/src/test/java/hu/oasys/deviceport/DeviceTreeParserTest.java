package hu.oasys.deviceport;

import org.junit.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import static org.junit.Assert.assertTrue;

public class DeviceTreeParserTest {
    @Test
    public void parsesRootLevelModelAndCompatibleProperties() {
        String parsed = DeviceTreeParser.parse(sampleFdt());
        assertTrue(parsed, parsed.contains("/model = " + '"' + "Demo Board|" + '"'));
        assertTrue(parsed, parsed.contains("/compatible = " + '"' + "vendor,board|" + '"'));
    }

    @Test
    public void rejectsTruncatedAndInvalidFdtBlobs() {
        assertTrue(DeviceTreeParser.parse(new byte[8]).startsWith("FDT unavailable:"));
        assertTrue(DeviceTreeParser.parse(new byte[64]).startsWith("FDT unavailable:"));
    }

    private static byte[] sampleFdt() {
        byte[] strings = concat(nul("model"), nul("compatible"));
        byte[] model = nul("Demo Board");
        byte[] compatible = nul("vendor,board");
        int structureOffset = 56;
        int stringsOffset = structureOffset + 68;
        int totalSize = stringsOffset + strings.length;
        ByteBuffer buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.BIG_ENDIAN);

        buffer.putInt(0xd00dfeed);
        buffer.putInt(totalSize);
        buffer.putInt(structureOffset);
        buffer.putInt(stringsOffset);
        buffer.putInt(40);
        buffer.putInt(17);
        buffer.putInt(16);
        buffer.putInt(0);
        buffer.putInt(strings.length);
        buffer.putInt(68);
        buffer.position(structureOffset);

        buffer.putInt(1);
        buffer.put((byte) 0);
        pad4(buffer);

        buffer.putInt(3);
        buffer.putInt(model.length);
        buffer.putInt(0);
        buffer.put(model);
        pad4(buffer);

        buffer.putInt(3);
        buffer.putInt(compatible.length);
        buffer.putInt(6);
        buffer.put(compatible);
        pad4(buffer);

        buffer.putInt(2);
        buffer.putInt(9);
        buffer.position(stringsOffset);
        buffer.put(strings);
        return buffer.array();
    }

    private static byte[] nul(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        return Arrays.copyOf(bytes, bytes.length + 1);
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    private static void pad4(ByteBuffer buffer) {
        while ((buffer.position() & 3) != 0) buffer.put((byte) 0);
    }
}
