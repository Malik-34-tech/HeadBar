package com.akira.island.island

import com.akira.island.core.ProgressInfo
import org.junit.Assert.*
import org.junit.Test

class GroupedProgressTest {
    private fun download(key: String, progress: Int, max: Int, time: Long, unknown: Boolean = false) =
        ProgressInfo(key, "example.download", key, null, progress, max, unknown, time)

    @Test fun emptyAndSingleKeepTheirMeaning() {
        assertTrue(progressActivities(emptyList()).isEmpty())
        val one = download("one", 10, 20, 1)
        val activities = progressActivities(listOf(one))
        assertEquals(1, activities.size)
        assertEquals(one, activities.single().p)
        assertEquals("progress:one", activities.single().id)
    }

    @Test fun multipleDownloadsAreSeparateActivitiesOldestFirst() {
        val a = download("a", 50, 100, 1)
        val b = download("b", 1000, 1000, 2)
        val activities = progressActivities(listOf(b, a))
        assertEquals(2, activities.size)
        assertEquals(listOf(a, b), activities.map { it.p })
        assertEquals(listOf("progress:a", "progress:b"), activities.map { it.id })
        // Each keeps its own progress; nothing is averaged into one pill.
        assertEquals(0.5f, activities[0].p.fraction, 0.001f)
        assertEquals(1.0f, activities[1].p.fraction, 0.001f)
    }

    @Test fun duplicateKeysNeverProduceDuplicateIds() {
        val activities = progressActivities(listOf(download("a", 10, 100, 1), download("a", 20, 100, 2)))
        assertEquals(listOf("progress:a"), activities.map { it.id })
    }

    @Test fun unknownSizesStayIndeterminatePerItem() {
        val activities = progressActivities(listOf(download("a", 20, 100, 1), download("b", 0, 0, 2, true)))
        assertEquals(2, activities.size)
        assertFalse(activities[0].p.indeterminate)
        assertTrue(activities[1].p.indeterminate)
    }
}
