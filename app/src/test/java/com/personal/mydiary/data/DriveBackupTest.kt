package com.personal.mydiary.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DriveBackupTest {
    @Test
    fun readsBackupListNewestFirst() {
        val body = """{"files":[
            {"id":"a","name":"MyDiary-backup-2026-11-27-090000.json","modifiedTime":"2026-11-27T09:00:00.000Z","size":"2048"},
            {"id":"b","name":"MyDiary-backup-2026-11-29-090000.json","modifiedTime":"2026-11-29T09:00:00.000Z","size":"4096"}
        ]}"""
        val files = DriveBackup.parseFiles(body)
        assertEquals(listOf("b", "a"), files.map { it.id })
        assertEquals(4096L, files[0].size)
    }

    @Test
    fun emptyListWhenNoBackups() {
        assertEquals(0, DriveBackup.parseFiles("{}").size)
    }
}

class DriveBackupPruneTest {
    private fun f(id: String, day: String, hour: Int) = DriveBackup.DriveFile(
        id, "MyDiary-backup-$day-${"%02d".format(hour)}0000.json",
        java.time.Instant.parse("${day}T${"%02d".format(hour)}:00:00Z").toEpochMilli(), 1,
    )

    @Test
    fun keepsEachDaysLatestForSevenDays() {
        val today = listOf(f("t1", "2026-11-29", 9), f("t2", "2026-11-29", 11), f("t3", "2026-11-29", 10))
        val older = (1..8).map { f("d$it", "2026-11-%02d".format(29 - it), 12) }
        val deleted = DriveBackup.toDelete(today + older).map { it.id }.toSet()
        // Today's 9:00 and 10:00 go; 11:00 stays. Six older days stay, the 7th and 8th oldest go.
        assertEquals(setOf("t1", "t3", "d7", "d8"), deleted)
    }
}

class DriveBackupSmallerBackupTest {
    @Test
    fun aSmallerNewerBackupNeverPushesOutTheDaysFullOne() {
        fun f(id: String, hour: Int, size: Long) = DriveBackup.DriveFile(
            id, "MyDiary-backup-2026-11-29-${"%02d".format(hour)}0000.json",
            java.time.Instant.parse("2026-11-29T${"%02d".format(hour)}:00:00Z").toEpochMilli(), size,
        )
        val full = f("full", 11, 250_000)
        val olderFull = f("older", 10, 240_000)
        val empty = f("empty", 12, 300)
        val deleted = DriveBackup.toDelete(listOf(full, olderFull, empty)).map { it.id }
        assertEquals(listOf("older"), deleted)
    }
}
