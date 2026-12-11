package hu.oasys.deviceport;

import org.junit.Test;
import static org.junit.Assert.*;

public class PrivacyFilterTest {
    @Test
    public void filtersIdentifierPropertiesButKeepsBuildInformation() {
        String input = "[ro.build.fingerprint]: [vendor/device/release]\n"
                + "[ro.serialno]: [ABC123456789]\n"
                + "[persist.sys.wifi.mac]: [00:11:22:33:44:55]\n";
        String output = PrivacyFilter.redactProperties(input);
        assertTrue(output.contains("vendor/device/release"));
        assertTrue(output.contains("[REDACTED]"));
        assertFalse(output.contains("ABC123456789"));
        assertFalse(output.contains("00:11:22:33:44:55"));
    }

    @Test
    public void redactsMacAndImeiLabelsInText() {
        String output = PrivacyFilter.redactText("wifi=aa:bb:cc:dd:ee:ff\nIMEI: 123456789012345\nserialno=ABC123456789\n");
        assertFalse(output.toLowerCase().contains("aa:bb:cc:dd:ee:ff"));
        assertFalse(output.contains("123456789012345"));
        assertFalse(output.contains("ABC123456789"));
        assertTrue(output.contains("[REDACTED"));
    }

    @Test
    public void omitsIdentityNamedDeviceTreeProperties() {
        assertTrue(PrivacyFilter.isSensitiveName("serial-number"));
        assertTrue(PrivacyFilter.isSensitiveName("mac-address"));
        assertTrue(PrivacyFilter.isSensitiveName("wifi-address"));
        assertFalse(PrivacyFilter.isSensitiveName("compatible"));
        assertFalse(PrivacyFilter.isSensitiveName("interrupts"));
    }

    @Test
    public void acceptsNulTerminatedDeviceTreeStrings() {
        assertTrue(PrivacyFilter.isPrintableText("MT6771V/W\0".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertTrue(PrivacyFilter.isPrintableText("main\0dma\0".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    public void rejectsBinaryRegisterAndInterruptCells() {
        assertFalse(PrivacyFilter.isPrintableText(new byte[]{0, 0, 0, 1, 0, 0, 0, 0}));
        assertFalse(PrivacyFilter.isPrintableText(new byte[]{0, 0, 0, 7, 0, 0, 0, 8, 0, 0, 0, 6}));
    }

    @Test
    public void rendersBinaryCellsAsLosslessHex() {
        assertEquals("hex:0000000100000000",
                PrivacyFilter.renderBytes(new byte[]{0, 0, 0, 1, 0, 0, 0, 0}));
    }

    @Test
    public void forcesPrintableLookingRegisterAndIrqCellsToHex() {
        byte[] printableCell = new byte[]{0x31, 0x32, 0x33, 0x34};
        assertTrue(PrivacyFilter.isPrintableText(printableCell));
        assertTrue(PrivacyFilter.isBinaryDeviceTreeProperty("reg"));
        assertTrue(PrivacyFilter.isBinaryDeviceTreeProperty("of_node/interrupts"));
        assertTrue(PrivacyFilter.isBinaryDeviceTreeProperty("interrupt-parent"));
        assertFalse(PrivacyFilter.isBinaryDeviceTreeProperty("clock-names"));
        assertEquals("hex:31323334", PrivacyFilter.renderBytes(printableCell, true));
    }

    @Test
    public void rejectsMalformedUtf8InsteadOfReplacingBytes() {
        assertFalse(PrivacyFilter.isPrintableText(new byte[]{(byte) 0xc3, (byte) 0x28, 0}));
    }

    @Test
    public void redactsIdentifiersInTextProperties() {
        String rendered = PrivacyFilter.renderBytes(
                "serialno=ABC123456789\0".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(rendered.contains("[REDACTED]"));
        assertFalse(rendered.contains("ABC123456789"));
    }
}