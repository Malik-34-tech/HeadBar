package com.akira.island.service

import org.junit.Assert.*
import org.junit.Test

class TransferLikeTest {
    @Test fun ongoingProgressCategoryCountsEvenWithoutExtras() {
        assertTrue(isTransferLike("progress", ongoing = true, title = "MovieBox", text = ""))
    }

    @Test fun ongoingTransferWordsCount() {
        assertTrue(isTransferLike(null, ongoing = true, title = "Downloading movie", text = ""))
        assertTrue(isTransferLike(null, ongoing = true, title = "Download in progress", text = "360P Movie 1.5MB/400.5MB"))
        assertTrue(isTransferLike("service", ongoing = true, title = "MovieBox", text = "Uploading 3 files"))
        assertTrue(isTransferLike(null, ongoing = true, title = "Sending…", text = ""))
        assertTrue(isTransferLike(null, ongoing = true, title = "Загрузка фильма", text = ""))
    }

    @Test fun finishedOrUnrelatedNotificationsDoNotCount() {
        assertFalse(isTransferLike("progress", ongoing = false, title = "Downloading movie", text = ""))
        assertFalse(isTransferLike(null, ongoing = false, title = "Download complete", text = ""))
        assertFalse(isTransferLike("service", ongoing = true, title = "VPN connected", text = ""))
        assertFalse(isTransferLike("status", ongoing = true, title = "Hotspot is on", text = "2 devices connected"))
        assertFalse(isTransferLike("call", ongoing = true, title = "Sending…", text = ""))
        assertFalse(isTransferLike("transport", ongoing = true, title = "Downloading movie", text = ""))
    }

    @Test fun customLayoutServiceDownloadCounts() {
        // MovieBox: custom RemoteViews, no readable text at all.
        assertTrue(isCustomServiceTransfer("com.moviebox", null, ongoingOrService = true, customView = true, text = ""))
        assertTrue(isCustomServiceTransfer("com.moviebox", "service", ongoingOrService = true, customView = true, text = ""))
        assertFalse(isCustomServiceTransfer("com.moviebox", null, ongoingOrService = false, customView = true, text = ""))
        assertFalse(isCustomServiceTransfer("com.moviebox", null, ongoingOrService = true, customView = false, text = ""))
        assertFalse(isCustomServiceTransfer("com.moviebox", null, ongoingOrService = true, customView = true, text = "VPN connected"))
        assertFalse(isCustomServiceTransfer("android", null, ongoingOrService = true, customView = true, text = ""))
        assertFalse(isCustomServiceTransfer("com.android.systemui", "status", ongoingOrService = true, customView = true, text = ""))
        assertFalse(isCustomServiceTransfer("com.example", "transport", ongoingOrService = true, customView = true, text = ""))
    }

    @Test fun sizePairInTextGivesRealFraction() {
        assertEquals(1.5f / 400.5f, parseSizeFraction("360P Movie [Hindi] 1.5MB/400.5MB")!!, 0.0001f)
        assertEquals(0.5f, parseSizeFraction("200 MB / 400 MB")!!, 0.0001f)
        assertEquals(0.25f, parseSizeFraction("512KiB/2MiB")!!, 0.0001f)
        assertEquals(1.0f, parseSizeFraction("400.5MB/400.5MB")!!, 0.0001f)
        assertEquals(0.5f, parseSizeFraction("500GB/1TB")!!, 0.0001f)
        assertEquals(1.5f / 400.5f, parseSizeFraction("1,5MB/400,5MB")!!, 0.0001f)
    }

    @Test fun speedsAndMalformedSizesGiveNoFraction() {
        assertNull(parseSizeFraction("Downloading at 2.5 MB/s"))
        assertNull(parseSizeFraction("no sizes here"))
        assertNull(parseSizeFraction("500MB/400MB"))
        assertNull(parseSizeFraction("1MB/2MB and 3MB/4MB"))
        assertNull(parseSizeFraction("0MB/0MB"))
    }
}
