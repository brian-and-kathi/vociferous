package com.brian.dialbuddy.telecom

import android.content.ComponentName
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.VoicemailContract
import android.util.Log
import com.brian.dialbuddy.domain.CarrierSyncTarget
import com.brian.dialbuddy.domain.DirtyDelete
import com.brian.dialbuddy.domain.VoicemailEntry
import com.brian.dialbuddy.domain.carrierSyncTarget
import com.brian.dialbuddy.domain.deletesToUpload
import com.brian.dialbuddy.domain.voicemailFetchTarget

class VoicemailAccessDenied(message: String) : SecurityException(message)

data class VoicemailMedia(
    val hasContent: Boolean,
    val sourcePackage: String?,
)

class VoicemailStore(private val resolver: ContentResolver) {
    fun load(): List<VoicemailEntry> {
        try {
            return query(FULL_PROJECTION)
        } catch (_: IllegalArgumentException) {
            return query(MIN_PROJECTION)
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail access denied")
        }
    }

    fun media(id: Long): VoicemailMedia {
        val uri = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, id)
        try {
            resolver.query(uri, MEDIA_PROJECTION, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return VoicemailMedia(hasContent = false, sourcePackage = null)
                val contentIndex = cursor.getColumnIndex(VoicemailContract.Voicemails.HAS_CONTENT)
                val packageIndex = cursor.getColumnIndex(VoicemailContract.Voicemails.SOURCE_PACKAGE)
                val hasContent = contentIndex >= 0 && !cursor.isNull(contentIndex) && cursor.getInt(contentIndex) == 1
                val source = if (packageIndex < 0) null else cursor.getString(packageIndex)
                return VoicemailMedia(hasContent, source)
            }
            return VoicemailMedia(hasContent = false, sourcePackage = null)
        } catch (_: IllegalArgumentException) {
            return VoicemailMedia(hasContent = true, sourcePackage = null)
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail access denied")
        }
    }

    fun fetch(context: Context, id: Long, sourcePackage: String?): Boolean {
        val target = voicemailFetchTarget(sourcePackage)
        val intent = Intent(VoicemailContract.ACTION_FETCH_VOICEMAIL).apply {
            setDataAndType(itemUri(id, target.packageName), VOICEMAIL_ITEM)
            if (target.receiverClass != null) {
                component = ComponentName(target.packageName, target.receiverClass)
            } else {
                setPackage(target.packageName)
            }
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
        }
        return try {
            context.sendBroadcast(intent)
            Log.i(TAG, "fetch id=$id")
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun delete(id: Long): Boolean {
        val source = try {
            media(id).sourcePackage
        } catch (_: VoicemailAccessDenied) {
            throw VoicemailAccessDenied("Voicemail delete denied")
        }
        if (markDirtyDelete(id, source)) return true
        return try {
            resolver.delete(itemUri(id, source), null, null) > 0
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail delete denied")
        }
    }

    /**
     * Rows already marked deleted stay on the carrier until the source app uploads them.
     * Fi only reads deletions newer than its cursor, so each pending row is rewritten
     * before the source is notified.
     */
    fun uploadPendingDeletes(context: Context) {
        val pending = deletesToUpload(pendingDeletes())
        if (pending.isEmpty()) return
        // One write keeps every pending row newer than Fi's cursor, and notifies once.
        if (rewritePendingDeletes() == 0) {
            for (row in pending) markDirtyDelete(row.id, row.sourcePackage)
        }
        val targets = pending.mapNotNull { carrierSyncTarget(it.sourcePackage) }.toSet()
        for (target in targets) {
            val intent = Intent(Intent.ACTION_PROVIDER_CHANGED).apply {
                component = ComponentName(target.packageName, target.receiverClass)
                setDataAndType(VoicemailContract.Voicemails.CONTENT_URI, VOICEMAIL_DIR)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            }
            try {
                context.sendBroadcast(intent)
            } catch (_: SecurityException) {
                Log.w(TAG, "carrier refused the voicemail change broadcast")
            }
        }
        Log.i(TAG, "asked carrier to upload ${pending.size} voicemail deletions")
    }

    private fun pendingDeletes(): List<DirtyDelete> {
        try {
            resolver.query(
                VoicemailContract.Voicemails.CONTENT_URI,
                PENDING_PROJECTION,
                "$DELETED=1 AND $DIRTY=1",
                null,
                null,
            )?.use { rows ->
                val idIndex = rows.getColumnIndexOrThrow(VoicemailContract.Voicemails._ID)
                val packageIndex = rows.getColumnIndex(VoicemailContract.Voicemails.SOURCE_PACKAGE)
                val pending = ArrayList<DirtyDelete>(rows.count)
                while (rows.moveToNext()) {
                    val source = if (packageIndex < 0 || rows.isNull(packageIndex)) {
                        null
                    } else {
                        rows.getString(packageIndex)
                    }
                    pending += DirtyDelete(rows.getLong(idIndex), source)
                }
                return pending
            }
            return emptyList()
        } catch (_: IllegalArgumentException) {
            return emptyList()
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail access denied")
        }
    }

    private fun rewritePendingDeletes(): Int {
        return try {
            resolver.update(
                VoicemailContract.Voicemails.CONTENT_URI,
                dirtyDeleteValues(),
                "$DELETED=1 AND $DIRTY=1",
                null,
            )
        } catch (_: IllegalArgumentException) {
            0
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail delete denied")
        }
    }

    private fun markDirtyDelete(id: Long, sourcePackage: String?): Boolean {
        return try {
            resolver.update(itemUri(id, sourcePackage), dirtyDeleteValues(), null, null) > 0
        } catch (_: IllegalArgumentException) {
            false
        } catch (error: SecurityException) {
            throw VoicemailAccessDenied(error.message ?: "Voicemail delete denied")
        }
    }

    private fun dirtyDeleteValues(): ContentValues = ContentValues().apply {
        put(VoicemailContract.Voicemails.DELETED, 1)
        put(VoicemailContract.Voicemails.DIRTY, 1)
        put(VoicemailContract.Voicemails.LAST_MODIFIED, System.currentTimeMillis())
    }

    fun itemUri(id: Long, sourcePackage: String?): Uri {
        val base = ContentUris.withAppendedId(VoicemailContract.Voicemails.CONTENT_URI, id)
        if (sourcePackage.isNullOrBlank()) return base
        return base.buildUpon()
            .appendQueryParameter(VoicemailContract.Voicemails.SOURCE_PACKAGE, sourcePackage)
            .build()
    }

    private fun query(projection: Array<String>): List<VoicemailEntry> {
        val cursor = resolver.query(
            VoicemailContract.Voicemails.CONTENT_URI,
            projection,
            null,
            null,
            "${VoicemailContract.Voicemails.DATE} DESC",
        ) ?: return emptyList()
        cursor.use { rows ->
            val idIndex = rows.getColumnIndexOrThrow(VoicemailContract.Voicemails._ID)
            val numberIndex = rows.getColumnIndex(VoicemailContract.Voicemails.NUMBER)
            val dateIndex = rows.getColumnIndex(VoicemailContract.Voicemails.DATE)
            val durationIndex = rows.getColumnIndex(VoicemailContract.Voicemails.DURATION)
            val archivedIndex = rows.getColumnIndex(VoicemailContract.Voicemails.ARCHIVED)
            val deletedIndex = rows.getColumnIndex(DELETED)
            val entries = ArrayList<VoicemailEntry>(rows.count)
            while (rows.moveToNext()) {
                val duration = if (durationIndex < 0 || rows.isNull(durationIndex)) {
                    null
                } else {
                    rows.getInt(durationIndex)
                }
                entries += VoicemailEntry(
                    id = rows.getLong(idIndex),
                    number = if (numberIndex < 0) null else rows.getString(numberIndex),
                    durationSeconds = duration,
                    dateMillis = if (dateIndex < 0) 0L else rows.getLong(dateIndex),
                    archived = archivedIndex >= 0 && rows.getInt(archivedIndex) == 1,
                    deleted = deletedIndex >= 0 && !rows.isNull(deletedIndex) && rows.getInt(deletedIndex) == 1,
                )
            }
            return entries
        }
    }

    private companion object {
        const val TAG = "VoicemailStore"
        const val DELETED = "deleted"
        const val DIRTY = "dirty"
        const val VOICEMAIL_DIR = "vnd.android.cursor.dir/voicemails"
        const val VOICEMAIL_ITEM = "vnd.android.cursor.item/voicemail"
        val PENDING_PROJECTION = arrayOf(
            VoicemailContract.Voicemails._ID,
            VoicemailContract.Voicemails.SOURCE_PACKAGE,
        )
        val FULL_PROJECTION = arrayOf(
            VoicemailContract.Voicemails._ID,
            VoicemailContract.Voicemails.NUMBER,
            VoicemailContract.Voicemails.DATE,
            VoicemailContract.Voicemails.DURATION,
            VoicemailContract.Voicemails.ARCHIVED,
            DELETED,
        )
        val MIN_PROJECTION = arrayOf(
            VoicemailContract.Voicemails._ID,
            VoicemailContract.Voicemails.NUMBER,
            VoicemailContract.Voicemails.DATE,
            VoicemailContract.Voicemails.DURATION,
        )
        val MEDIA_PROJECTION = arrayOf(
            VoicemailContract.Voicemails.HAS_CONTENT,
            VoicemailContract.Voicemails.SOURCE_PACKAGE,
        )
    }
}
