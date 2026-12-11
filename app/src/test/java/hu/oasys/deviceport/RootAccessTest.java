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
}
