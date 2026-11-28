package com.anindra.alarmclockwithsync.domain.sync

import com.anindra.alarmclockwithsync.domain.model.Alarm
import org.junit.Assert.assertEquals
import org.junit.Test

class ConflictResolverTest {

    private val local = Alarm(
        id = "a", hour = 7, minute = 0, label = "local", updatedAt = 100,
        soundUri = "content://sound/1", soundTitle = "Beep", requestCode = 5,
        snoozedUntil = 999, nextTriggerAt = 1234,
    )

    @Test fun `new remote alarm is inserted without local-only fields`() {
        val remote = local.copy(id = "b")
        val result = ConflictResolver.merge(null, remote) as ConflictResolver.Result.Apply
        assertEquals(remote.copy(soundUri = null, requestCode = 0, snoozedUntil = null, nextTriggerAt = null), result.merged)
    }

    @Test fun `unknown remote tombstone is ignored`() =
        assertEquals(ConflictResolver.Result.KeepLocal, ConflictResolver.merge(null, local.copy(deleted = true)))

    @Test fun `older or equal remote keeps local`() {
        assertEquals(ConflictResolver.Result.KeepLocal, ConflictResolver.merge(local, local.copy(label = "old", updatedAt = 99)))
        assertEquals(ConflictResolver.Result.KeepLocal, ConflictResolver.merge(local, local.copy(label = "same", updatedAt = 100)))
    }

    @Test fun `newer remote wins but keeps local-only fields`() {
        val remote = local.copy(label = "remote", hour = 8, updatedAt = 200, soundUri = null, requestCode = 0, snoozedUntil = null, nextTriggerAt = null)
        val merged = (ConflictResolver.merge(local, remote) as ConflictResolver.Result.Apply).merged
        assertEquals("remote", merged.label)
        assertEquals(8, merged.hour)
        assertEquals("content://sound/1", merged.soundUri)
        assertEquals(5, merged.requestCode)
        assertEquals(999L, merged.snoozedUntil)
        assertEquals(1234L, merged.nextTriggerAt)
    }

    @Test fun `newer remote with a different sound drops the local sound uri`() {
        val remote = local.copy(soundTitle = "Chimes", updatedAt = 200)
        val merged = (ConflictResolver.merge(local, remote) as ConflictResolver.Result.Apply).merged
        assertEquals(null, merged.soundUri)
    }

    @Test fun `newer remote tombstone is applied`() {
        val merged = (ConflictResolver.merge(local, local.copy(deleted = true, updatedAt = 200)) as ConflictResolver.Result.Apply).merged
        assertEquals(true, merged.deleted)
    }
}
