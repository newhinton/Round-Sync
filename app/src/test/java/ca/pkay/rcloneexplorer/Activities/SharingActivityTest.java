package ca.pkay.rcloneexplorer.Activities;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class SharingActivityTest {

    @Test
    public void allowsOnlyContentScheme() {
        assertTrue(SharingActivity.isAllowedShareScheme("content"));
        assertTrue(SharingActivity.isAllowedShareScheme("CONTENT"));
        assertFalse(SharingActivity.isAllowedShareScheme("file"));
        assertFalse(SharingActivity.isAllowedShareScheme(null));
        assertFalse(SharingActivity.isAllowedShareScheme("http"));
        assertFalse(SharingActivity.isAllowedShareScheme("https"));
        assertFalse(SharingActivity.isAllowedShareScheme("android.resource"));
    }

    @Test
    public void stripsMultiUserPrefixAndRejectsOwnAuthorities() {
        Set<String> own = new HashSet<>(Arrays.asList(
                "de.schuelken.cloudbridge.vcp",
                "de.schuelken.cloudbridge.fileprovider"
        ));

        assertEquals("de.schuelken.cloudbridge.vcp", SharingActivity.normalizeAuthority("10@de.schuelken.cloudbridge.vcp"));
        assertNull(SharingActivity.normalizeAuthority(""));
        assertNull(SharingActivity.normalizeAuthority("10@"));

        assertTrue(SharingActivity.isOwnAuthority("de.schuelken.cloudbridge.vcp", own));
        assertTrue(SharingActivity.isOwnAuthority("0@DE.SCHUELKEN.CLOUDBRIDGE.FILEPROVIDER", own));
        assertFalse(SharingActivity.isOwnAuthority("com.android.externalstorage.documents", own));
    }

    @Test
    public void resolvedProviderCheckAllowsNullOnAndroid11AndBlocksOwnPackageOrUid() {
        assertFalse(SharingActivity.isResolvedOwnProvider(null, -1, "de.schuelken.cloudbridge", 10234));
        assertFalse(SharingActivity.isResolvedOwnProvider("com.google.android.apps.photos", 10555, "de.schuelken.cloudbridge", 10234));
        assertTrue(SharingActivity.isResolvedOwnProvider("de.schuelken.cloudbridge", 10999, "de.schuelken.cloudbridge", 10234));
        assertTrue(SharingActivity.isResolvedOwnProvider("com.other.pkg", 10234, "de.schuelken.cloudbridge", 10234));
    }

    @Test
    public void blocksInternalDataDirBindMountsAndProcSelf() {
        String dataDir = "/data/user/0/de.schuelken.cloudbridge";
        String pkg = "de.schuelken.cloudbridge";
        assertTrue(SharingActivity.isInternalPrivatePath(dataDir + "/files/rclone.conf", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/data/data/" + pkg + "/files/rclone.conf", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/data/user/10/" + pkg + "/files/rclone.conf", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/data/user_de/0/" + pkg + "/shared_prefs/a.xml", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/proc/self/fd/3", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/proc/1234/environ", dataDir, pkg));
        assertTrue(SharingActivity.isInternalPrivatePath("/proc", dataDir, pkg));
        assertFalse(SharingActivity.isInternalPrivatePath("/storage/emulated/0/Download/photo.jpg", dataDir, pkg));
    }

    @Test
    public void blocksExternalAppPrivateDirsAndAndroidDataSegment() {
        String dataDir = "/data/user/0/de.schuelken.cloudbridge";
        String pkg = "de.schuelken.cloudbridge";
        String extFiles = "/storage/emulated/0/Android/data/" + pkg + "/files";
        String extCache = "/storage/emulated/0/Android/data/" + pkg + "/cache";

        assertTrue(SharingActivity.isInternalPrivatePath(extFiles, dataDir, pkg, extFiles, extCache));
        assertTrue(SharingActivity.isInternalPrivatePath(extFiles + "/logs/debug.log", dataDir, pkg, extFiles, extCache));
        assertTrue(SharingActivity.isInternalPrivatePath(extCache + "/preview/secret.jpg", dataDir, pkg, extFiles, extCache));
        assertTrue(SharingActivity.isInternalPrivatePath("/sdcard/Android/data/" + pkg + "/files/a.txt", dataDir, pkg, null, null));
        assertTrue(SharingActivity.isInternalPrivatePath("/sdcard/Android/data/" + pkg, dataDir, pkg, null, null));
        assertFalse(SharingActivity.isInternalPrivatePath("/sdcard/Android/data/" + pkg + ".other/files/a.txt", dataDir, pkg, extFiles, extCache));
        assertFalse(SharingActivity.isInternalPrivatePath("/storage/emulated/0/Download/photo.jpg", dataDir, pkg, extFiles, extCache));
    }
}
