package com.akira.island.update

import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    // The self-updater is configured for Malik-34-tech/HeadBar, so only
    // release assets from that repository are accepted — never a foreign APK.
    @Test fun releaseIgnoresForeignAndDebugAssetsAndKeepsTheRealApk() {
        val result = UpdateChecker.parseRelease("""{
            "tag_name":"v1.8.0","body":"New version","assets":[
                {"name":"HeadBar.apk","browser_download_url":"https://evil.test/app.apk","size":100},
                {"name":"app-debug.apk","browser_download_url":"https://github.com/Malik-34-tech/HeadBar/releases/download/v1.8.0/app-debug.apk","size":100},
                {"name":"HeadBar.apk","browser_download_url":"https://github.com/Malik-34-tech/HeadBar/releases/download/v1.8.0/HeadBar.apk","size":100}
            ]}""")!!
        assertEquals("1.8.0", result.version)
        assertTrue(result.apkUrl!!.endsWith("/v1.8.0/HeadBar.apk"))
        assertEquals(100L, result.sizeBytes)
    }

    @Test fun releaseRejectsAssetsFromOtherRepositories() {
        // The old owner's repository is no longer trusted.
        val result = UpdateChecker.parseRelease("""{"tag_name":"v1.7.1","assets":[
            {"name":"DynamicIsland.apk","browser_download_url":"https://github.com/Arusaky/Dynamic-Island-/releases/download/v1.7.1/DynamicIsland.apk","size":2822408}
        ]}""")!!
        assertEquals("1.7.1", result.version)
        assertNull(result.apkUrl)
    }

    @Test fun oversizedReleaseCanBeShownButItsApkCannotBeDownloaded() {
        val result = UpdateChecker.parseRelease("""{"tag_name":"v1.8.0","assets":[
            {"name":"app.apk","browser_download_url":"https://github.com/Malik-34-tech/HeadBar/releases/download/v1.8.0/app.apk","size":999999999999}
        ]}""")!!
        assertNull(result.apkUrl)
    }
}
