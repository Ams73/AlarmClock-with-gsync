package com.anindra.alarmclockwithsync.domain.sync

import com.anindra.alarmclockwithsync.domain.model.Alarm

/** Last-write-wins merge of a remote alarm into local state. */
object ConflictResolver {

    sealed interface Result {
        /** Keep local as is: it's newer or equal, or the remote is a tombstone for an alarm we never had. */
        data object KeepLocal : Result

        /** Write this merged alarm locally. */
        data class Apply(val merged: Alarm) : Result
    }

    fun merge(local: Alarm?, remote: Alarm): Result {
        if (local == null) {
            // Never create a local row just to hold a tombstone.
            return if (remote.deleted) Result.KeepLocal else Result.Apply(remote.withoutLocalFields())
        }
        if (remote.updatedAt <= local.updatedAt) return Result.KeepLocal
        // Remote wins for synced content; keep this device's local-only fields.
        // The sound URI is device-specific, so keep it only if the same sound is still selected.
        return Result.Apply(
            remote.copy(
                soundUri = if (remote.soundTitle == local.soundTitle) local.soundUri else null,
                requestCode = local.requestCode,
                snoozedUntil = local.snoozedUntil,
                nextTriggerAt = local.nextTriggerAt,
            )
        )
    }

    private fun Alarm.withoutLocalFields() =
        copy(soundUri = null, requestCode = 0, snoozedUntil = null, nextTriggerAt = null)
}
