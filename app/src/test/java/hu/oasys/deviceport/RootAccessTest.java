package hu.oasys.deviceport;

import org.junit.Test;
import static org.junit.Assert.*;

public class RootAccessTest {
    @Test
    public void grantsOnlyForSuccessfulUidZeroProbe() {
        assertTrue(RootAccess.isUidZero(0, "0\n"));
        assertTrue(RootAccess.isUidZero(0, " 0 "));
    }

    @Test
    public void rejectsNonRootAndFailedCommands() {
        assertFalse(RootAccess.isUidZero(0, "2000\n"));
        assertFalse(RootAccess.isUidZero(1, "0\n"));
        assertFalse(RootAccess.isUidZero(0, "uid=0(root)"));
        assertFalse(RootAccess.isUidZero(0, ""));
        assertFalse(RootAccess.isUidZero(0, null));
    }

    @Test
    public void privilegedInventoryScriptsEndSuccessfullyAfterOptionalReads() {
        assertTrue(RootAccess.driverInventoryCommand().trim().endsWith("exit 0"));
        assertTrue(RootAccess.liveMetricsCommand().trim().endsWith("exit 0"));
        assertTrue(RootAccess.bootDiagnosticsCommand().trim().endsWith("exit 0"));
        assertTrue(RootAccess.deviceTreeInventoryCommand().trim().endsWith("exit 0"));
    }

    @Test
    public void privilegedCommandsIncludeAllExpectedDataSources() {
        assertTrue(RootAccess.driverInventoryCommand().contains("/proc/modules"));
        assertTrue(RootAccess.driverInventoryCommand().contains("base=/sys/bus/$bus"));
        assertTrue(RootAccess.driverInventoryCommand().contains("platform i2c spi usb mmc"));
        assertTrue(RootAccess.driverInventoryCommand().contains("OF_COMPATIBLE"));
        assertTrue(RootAccess.deviceTreeInventoryCommand().contains("/proc/device-tree"));
        assertTrue(RootAccess.liveMetricsCommand().contains("thermal_zone"));
    }
}
