package ca.pkay.rcloneexplorer;

import org.junit.Test;
import static org.junit.Assert.*;

public class RcloneDiagnosticsTest {
    @Test public void detectsSharedClientRetirementWithoutTreatingOrdinaryDebugAsWarning() {
        assertTrue(RcloneDiagnostics.isSharedClientRetirement("WARNING: shared client_id is being retired"));
        assertFalse(RcloneDiagnostics.isSharedClientRetirement("DEBUG: ModTime is unsupported"));
        assertFalse(RcloneDiagnostics.isSharedClientRetirement("WARNING: personal client ID is deprecated"));
    }
    @Test public void recognizesSignalCancellationButNotQuotaFailure() {
        assertTrue(RcloneDiagnostics.isCancellation(130));
        assertTrue(RcloneDiagnostics.isCancellation(143));
        assertFalse(RcloneDiagnostics.isCancellation(1));
        assertFalse(RcloneDiagnostics.isCancellation(0));
    }

    @Test public void acceptsOnlyCompletedSmbListingsAfterTemporaryFailure() {
        assertTrue(RcloneDiagnostics.hasCompletedSmbListing(5, true, true));
        assertFalse(RcloneDiagnostics.hasCompletedSmbListing(5, true, false));
        assertFalse(RcloneDiagnostics.hasCompletedSmbListing(5, false, true));
        assertFalse(RcloneDiagnostics.hasCompletedSmbListing(1, true, true));
        assertFalse(RcloneDiagnostics.hasCompletedSmbListing(143, true, true));
    }
}
