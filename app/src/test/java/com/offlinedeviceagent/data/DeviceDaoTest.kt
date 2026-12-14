package com.offlinedeviceagent.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceDaoTest {
    private lateinit var context: Context
    private lateinit var database: DeviceDatabase
    private lateinit var dao: DeviceDao

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, DeviceDatabase::class.java).allowMainThreadQueries().build()
        dao = database.deviceDao()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun filtersOrderCountAndGroupBy() = runBlocking {
        dao.insertCalls(
            listOf(
                CallEntity(1, 1000, "Mom", 30, "missed"),
                CallEntity(2, 3000, "Mom", 180, "outgoing"),
                CallEntity(3, 2000, "Rahul", 45, "missed"),
            ),
        )

        val newest = dao.newestCalls(10)
        assertEquals(listOf(2L, 3L, 1L), newest.map { it.id })

        val momCount = dao.count(QueryBuilder.count(com.offlinedeviceagent.core.SheetKind.CALL, com.offlinedeviceagent.core.QueryFilters(fromName = "Mom")))
        assertEquals(2, momCount)

        val missedCount = dao.count(QueryBuilder.count(com.offlinedeviceagent.core.SheetKind.CALL, com.offlinedeviceagent.core.QueryFilters(status = "missed")))
        assertEquals(2, missedCount)

        val group = dao.groupedValues(
            QueryBuilder.group(
                com.offlinedeviceagent.core.SheetKind.CALL,
                com.offlinedeviceagent.core.QueryFilters(),
                com.offlinedeviceagent.core.DataColumn.STATUS,
            ),
        )
        assertEquals("missed", group.first().value)
        assertTrue(group.any { it.value == "outgoing" && it.count == 1 })
    }
}
