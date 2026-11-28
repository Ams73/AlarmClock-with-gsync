package com.anindra.alarmclockwithsync.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.model.RepeatRule
import com.anindra.alarmclockwithsync.domain.model.RepeatRuleCodec

@Entity(tableName = "alarms", indices = [Index(value = ["requestCode"], unique = true)])
data class AlarmEntity(
    @PrimaryKey val id: String,
    val requestCode: Int,
    val hour: Int,
    val minute: Int,
    val label: String,
    val enabled: Boolean,
    /** [RepeatRuleCodec] string. */
    val repeat: String,
    val soundUri: String?,
    val soundTitle: String?,
    val vibrate: Boolean,
    val snoozeMinutes: Int,
    val updatedAt: Long,
    val deleted: Boolean,
    /** True when this row has local changes not yet pushed to Firestore. */
    val dirty: Boolean,
    val snoozedUntil: Long?,
    val nextTriggerAt: Long?,
) {
    fun toDomain() = Alarm(
        id = id,
        hour = hour,
        minute = minute,
        label = label,
        enabled = enabled,
        repeat = RepeatRuleCodec.decode(repeat) ?: RepeatRule.Once,
        soundUri = soundUri,
        soundTitle = soundTitle,
        vibrate = vibrate,
        snoozeMinutes = snoozeMinutes,
        updatedAt = updatedAt,
        deleted = deleted,
        requestCode = requestCode,
        snoozedUntil = snoozedUntil,
        nextTriggerAt = nextTriggerAt,
    )

    companion object {
        fun from(alarm: Alarm, requestCode: Int, dirty: Boolean) = AlarmEntity(
            id = alarm.id,
            requestCode = requestCode,
            hour = alarm.hour,
            minute = alarm.minute,
            label = alarm.label,
            enabled = alarm.enabled,
            repeat = RepeatRuleCodec.encode(alarm.repeat),
            soundUri = alarm.soundUri,
            soundTitle = alarm.soundTitle,
            vibrate = alarm.vibrate,
            snoozeMinutes = alarm.snoozeMinutes,
            updatedAt = alarm.updatedAt,
            deleted = alarm.deleted,
            dirty = dirty,
            snoozedUntil = alarm.snoozedUntil,
            nextTriggerAt = alarm.nextTriggerAt,
        )
    }
}
