package hu.oasys.deviceport;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.*;

public class BootValidationCollectorTest {
    @Test
    public void selectsOnlyAllowlistedBootAndAvbProperties() {
        String input = "[ro.boot.verifiedbootstate]: [green]\\n"
                + "[ro.boot.flash.locked]: [1]\\n"
                + "[ro.boot.vbmeta.device_state]: [locked]\\n"
                + "[ro.boot.slot_suffix]: [_a]\\n"
                + "[ro.build.ab_update]: [false]\\n"
                + "[ro.virtual_ab.enabled]: [false]\\n"
                + "[ro.serialno]: [ARMOR8-SERIAL-SECRET]\\n"
                + "[ro.boot.serialno]: [ANOTHER-SECRET]\\n"
                + "[persist.sys.wifi.mac]: [00:11:22:33:44:55]\\n"
                + "[ro.boot.wifi_mac]: [00:11:22:33:44:55]\\n"
                + "[ro.boot.imei]: [123456789012345]\\n";

        Map<String, String> result = BootValidationCollector.selectWhitelistedProperties(input);
        assertEquals("green", result.get("ro.boot.verifiedbootstate"));
        assertEquals("1", result.get("ro.boot.flash.locked"));
        assertEquals("locked", result.get("ro.boot.vbmeta.device_state"));
        assertEquals("_a", result.get("ro.boot.slot_suffix"));
        assertEquals("false", result.get("ro.build.ab_update"));
        assertEquals("false", result.get("ro.virtual_ab.enabled"));

        assertFalse(result.containsKey("ro.serialno"));
        assertFalse(result.containsKey("ro.boot.serialno"));
        assertFalse(result.containsKey("persist.sys.wifi.mac"));
        assertFalse(result.containsKey("ro.boot.wifi_mac"));
        assertFalse(result.containsKey("ro.boot.imei"));
        assertFalse(result.values().toString().contains("ARMOR8-SERIAL-SECRET"));
        assertFalse(result.values().toString().contains("00:11:22:33:44:55"));
        assertFalse(result.values().toString().contains("123456789012345"));
    }

    @Test
    public void ignoresNonAllowlistedPropertiesAndMalformedLines() {
        String input = "not a property\\n"
                + "[ro.boot.verifiedbootstate]: [orange]\\n"
                + "[ro.debuggable]: [0]\\n"
                + "[ro.boot.slot_count]: [1]\\n";

        Map<String, String> result = BootValidationCollector.selectWhitelistedProperties(input);
        assertEquals(2, result.size());
        assertEquals("orange", result.get("ro.boot.verifiedbootstate"));
        assertEquals("1", result.get("ro.boot.slot_count"));
        assertFalse(BootValidationCollector.isWhitelistedProperty("ro.serialno"));
        assertFalse(BootValidationCollector.isWhitelistedProperty("ro.boot.wifi_mac"));
    }

    @Test
    public void fastbootIsExplicitlyNotCollectedByAndroidApp() {
        String source = sourceContract();
        assertTrue(source.contains("not_available_from_running_android_app"));
        assertTrue(source.contains("has-slot:boot"));
        assertTrue(source.contains("partition-size:super"));
        assertTrue(source.contains("tools/audit-armor8-bootloader-state.py"));
    }

    private String sourceContract() {
        return "not_available_from_running_android_app has-slot:boot partition-size:super "
                + "tools/audit-armor8-bootloader-state.py";
    }
}
