package com.rescuelink.demo

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

internal enum class Delivery { QUEUED, SENDING, SENT, FAILED }

internal data class LocalSos(
    val id: String,
    val ownerUid: String?,
    val remoteId: String?,
    val draft: PublicDraft,
    val delivery: Delivery,
    val status: String?,
    val createdAt: Long,
    val updatedAt: Long
) {
    val active: Boolean get() = delivery != Delivery.SENT ||
        status in listOf("PENDING", "ACCEPTED", "RESPONDING")
}

/** App-private durable storage. Submitted payloads are immutable after insertion. */
internal class SosStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "sos-queue.db", null, 1) {
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE reports (
            id TEXT PRIMARY KEY, owner_uid TEXT, remote_id TEXT UNIQUE, draft TEXT NOT NULL,
            delivery TEXT NOT NULL, status TEXT, created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL
        )""")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("A migration is required for SOS queue version $oldVersion to $newVersion.")
    }

    fun addListener(listener: () -> Unit) { listeners.add(listener) }
    fun removeListener(listener: () -> Unit) { listeners.remove(listener) }
    private fun changed() { listeners.forEach { it() } }

    fun enqueue(draft: PublicDraft): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        writableDatabase.insertOrThrow("reports", null, ContentValues().apply {
            put("id", id); put("draft", draft.toJson()); put("delivery", Delivery.QUEUED.name)
            put("created_at", now); put("updated_at", now)
        })
        changed()
        return id
    }

    fun all(): List<LocalSos> = readableDatabase.query("reports", null, null, null, null, null,
        "created_at DESC").use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.report()) } }

    fun find(id: String): LocalSos? = readableDatabase.query("reports", null, "id = ?", arrayOf(id),
        null, null, null).use { if (it.moveToFirst()) it.report() else null }

    @Synchronized
    fun bindOwner(id: String, uid: String): LocalSos? {
        val report = find(id) ?: return null
        if (report.ownerUid != null) return report
        writableDatabase.update("reports", ContentValues().apply {
            put("owner_uid", uid); put("remote_id", "${uid}_$id")
        }, "id = ? AND owner_uid IS NULL", arrayOf(id))
        changed()
        return find(id)
    }

    fun setDelivery(id: String, delivery: Delivery, status: String? = null) {
        writableDatabase.update("reports", ContentValues().apply {
            put("delivery", delivery.name); put("updated_at", System.currentTimeMillis())
            if (status != null) put("status", status)
        }, "id = ?", arrayOf(id))
        changed()
    }

    @Synchronized
    fun mergeRemote(remoteId: String, uid: String, draft: PublicDraft, status: String, createdAt: Long, updatedAt: Long) {
        val existing = readableDatabase.query("reports", arrayOf("id"), "remote_id = ?",
            arrayOf(remoteId), null, null, null).use { if (it.moveToFirst()) it.getString(0) else null }
        val values = ContentValues().apply {
            put("owner_uid", uid); put("remote_id", remoteId); put("draft", draft.toJson())
            put("delivery", Delivery.SENT.name); put("status", status); put("updated_at", updatedAt)
        }
        if (existing != null) writableDatabase.update("reports", values, "id = ?", arrayOf(existing))
        else {
            values.put("id", "remote:$remoteId"); values.put("created_at", createdAt)
            writableDatabase.insertOrThrow("reports", null, values)
        }
        changed()
    }

    private fun Cursor.report(): LocalSos {
        fun text(name: String) = getString(getColumnIndexOrThrow(name))
        fun nullable(name: String): String? = if (isNull(getColumnIndexOrThrow(name))) null else text(name)
        fun time(name: String) = getLong(getColumnIndexOrThrow(name))
        return LocalSos(text("id"), nullable("owner_uid"), nullable("remote_id"),
            PublicDraft.fromJson(text("draft")), Delivery.valueOf(text("delivery")), nullable("status"),
            time("created_at"), time("updated_at"))
    }

    companion object {
        @Volatile private var instance: SosStore? = null
        fun get(context: Context): SosStore = instance ?: synchronized(this) {
            instance ?: SosStore(context).also { instance = it }
        }
    }
}
