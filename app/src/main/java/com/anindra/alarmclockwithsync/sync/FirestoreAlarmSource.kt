package com.anindra.alarmclockwithsync.sync

import android.util.Log
import com.anindra.alarmclockwithsync.domain.model.Alarm
import com.anindra.alarmclockwithsync.domain.model.RepeatRuleCodec
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firestore layout: users/{uid}/alarms/{alarmId}.
 *
 * `updatedAt` (device clock) decides conflicts; `serverUpdatedAt` (server clock) is only the pull
 * cursor, so devices with wrong clocks can't hide changes from each other.
 * Local-only fields (sound URI, request code, snooze, next trigger) are never uploaded.
 */
@Singleton
class FirestoreAlarmSource @Inject constructor() {

    data class Pulled(val alarms: List<Alarm>, val maxServerTimeMillis: Long)

    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    private fun alarms(uid: String): CollectionReference =
        db.collection("users").document(uid).collection("alarms")

    suspend fun push(uid: String, alarms: List<Alarm>) {
        // Firestore batches are limited to 500 writes.
        for (chunk in alarms.chunked(400)) {
            val batch = db.batch()
            for (a in chunk) batch.set(alarms(uid).document(a.id), toMap(a))
            batch.commit().await()
        }
    }

    suspend fun pullSince(uid: String, sinceServerMillis: Long): Pulled {
        val query = if (sinceServerMillis > 0) {
            alarms(uid).whereGreaterThan(SERVER_UPDATED_AT, Timestamp(Date(sinceServerMillis)))
        } else {
            alarms(uid)
        }
        val snapshot = query.get(Source.SERVER).await()
        var max = sinceServerMillis
        val result = snapshot.documents.mapNotNull { doc ->
            doc.getTimestamp(SERVER_UPDATED_AT)?.toDate()?.time?.let { if (it > max) max = it }
            fromSnapshot(doc)
        }
        return Pulled(result, max)
    }

    /**
     * Values are clamped to the limits in firestore.rules: a batch is rejected as a whole, so one
     * out-of-range alarm (e.g. a very long ringtone name) would otherwise block every sync.
     */
    private fun toMap(a: Alarm): Map<String, Any?> = mapOf(
        "hour" to a.hour,
        "minute" to a.minute,
        "label" to a.label.take(100),
        "enabled" to a.enabled,
        "repeat" to RepeatRuleCodec.encode(a.repeat),
        "soundTitle" to a.soundTitle?.take(200),
        "vibrate" to a.vibrate,
        "snoozeMinutes" to a.snoozeMinutes.coerceIn(1, 60),
        "updatedAt" to a.updatedAt,
        "deleted" to a.deleted,
        SERVER_UPDATED_AT to FieldValue.serverTimestamp(),
    )

    /** Defensive parse: a malformed document is skipped, never crashes the app. */
    private fun fromSnapshot(doc: DocumentSnapshot): Alarm? = try {
        Alarm(
            id = doc.id,
            hour = doc.getLong("hour")!!.toInt(),
            minute = doc.getLong("minute")!!.toInt(),
            label = doc.getString("label").orEmpty(),
            enabled = doc.getBoolean("enabled") ?: true,
            repeat = RepeatRuleCodec.decode(doc.getString("repeat")!!)!!,
            soundTitle = doc.getString("soundTitle"),
            vibrate = doc.getBoolean("vibrate") ?: true,
            snoozeMinutes = (doc.getLong("snoozeMinutes") ?: 10L).toInt().coerceIn(1, 60),
            updatedAt = doc.getLong("updatedAt") ?: 0L,
            deleted = doc.getBoolean("deleted") ?: false,
        )
    } catch (e: Exception) {
        Log.w("FirestoreAlarmSource", "Skipping malformed alarm document ${doc.id}", e)
        null
    }

    private companion object {
        const val SERVER_UPDATED_AT = "serverUpdatedAt"
    }
}
