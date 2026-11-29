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
