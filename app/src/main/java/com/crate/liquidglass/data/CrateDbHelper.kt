package com.crate.liquidglass.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class CrateDbHelper(context: Context) : SQLiteOpenHelper(context, "crate_android_v1.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE queued_beams (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL,
                note TEXT DEFAULT '',
                target TEXT DEFAULT 'BOTH',
                action TEXT DEFAULT 'SCAN_FAST',
                status TEXT DEFAULT 'pending',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE ideas (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                sync_uid TEXT UNIQUE NOT NULL,
                title TEXT NOT NULL,
                artist TEXT DEFAULT '',
                mashup_with TEXT DEFAULT '',
                source_url TEXT DEFAULT '',
                folder_name TEXT DEFAULT '',
                notes TEXT DEFAULT '',
                is_fav INTEGER DEFAULT 0,
                is_liked INTEGER DEFAULT 0,
                created_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE local_downloads (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                url TEXT NOT NULL,
                format TEXT NOT NULL,
                file_path TEXT DEFAULT '',
                status TEXT DEFAULT 'downloading',
                progress INTEGER DEFAULT 0,
                error_msg TEXT DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun addQueuedBeam(url: String, note: String, target: String, action: String): Long {
        val cv = ContentValues().apply {
            put("url", url.trim())
            put("note", note.trim())
            put("target", target)
            put("action", action)
            put("status", "pending")
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("queued_beams", null, cv)
    }

    fun getAllBeams(): List<QueuedBeam> {
        val out = mutableListOf<QueuedBeam>()
        readableDatabase.rawQuery("SELECT * FROM queued_beams ORDER BY id DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    QueuedBeam(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        url = c.getString(c.getColumnIndexOrThrow("url")),
                        note = c.getString(c.getColumnIndexOrThrow("note")),
                        target = c.getString(c.getColumnIndexOrThrow("target")),
                        action = c.getString(c.getColumnIndexOrThrow("action")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun updateBeamStatus(id: Long, status: String) {
        val cv = ContentValues().apply { put("status", status) }
        writableDatabase.update("queued_beams", cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteBeam(id: Long) {
        writableDatabase.delete("queued_beams", "id=?", arrayOf(id.toString()))
    }

    fun upsertIdea(
        title: String,
        artist: String = "",
        mashupWith: String = "",
        sourceUrl: String = "",
        folderName: String = "",
        notes: String = "",
        isFav: Boolean = false,
        isLiked: Boolean = false,
        syncUid: String = UUID.randomUUID().toString(),
        createdAt: String = nowIso()
    ) {
        val cv = ContentValues().apply {
            put("sync_uid", syncUid)
            put("title", title.trim())
            put("artist", artist.trim())
            put("mashup_with", mashupWith.trim())
            put("source_url", sourceUrl.trim())
            put("folder_name", folderName.trim())
            put("notes", notes.trim())
            put("is_fav", if (isFav) 1 else 0)
            put("is_liked", if (isLiked) 1 else 0)
            put("created_at", createdAt.ifBlank { nowIso() })
        }
        writableDatabase.insertWithOnConflict("ideas", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAllIdeas(): List<PhoneIdea> {
        val out = mutableListOf<PhoneIdea>()
        readableDatabase.rawQuery("SELECT * FROM ideas ORDER BY is_fav DESC, id DESC", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    PhoneIdea(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        syncUid = c.getString(c.getColumnIndexOrThrow("sync_uid")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        artist = c.getString(c.getColumnIndexOrThrow("artist")),
                        mashupWith = c.getString(c.getColumnIndexOrThrow("mashup_with")),
                        sourceUrl = c.getString(c.getColumnIndexOrThrow("source_url")),
                        folderName = c.getString(c.getColumnIndexOrThrow("folder_name")),
                        notes = c.getString(c.getColumnIndexOrThrow("notes")),
                        isFav = c.getInt(c.getColumnIndexOrThrow("is_fav")) == 1,
                        isLiked = c.getInt(c.getColumnIndexOrThrow("is_liked")) == 1,
                        createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun setIdeasFolder(ids: List<Long>, folderName: String) {
        val cv = ContentValues().apply { put("folder_name", folderName.trim()) }
        for (id in ids) writableDatabase.update("ideas", cv, "id=?", arrayOf(id.toString()))
    }

    fun toggleIdeaFlag(id: Long, field: String, value: Boolean) {
        val cv = ContentValues().apply { put(field, if (value) 1 else 0) }
        writableDatabase.update("ideas", cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteIdea(id: Long) {
        writableDatabase.delete("ideas", "id=?", arrayOf(id.toString()))
    }

    fun addLocalDownload(title: String, url: String, format: String): Long {
        val cv = ContentValues().apply {
            put("title", title)
            put("url", url)
            put("format", format)
            put("status", "downloading")
            put("progress", 0)
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("local_downloads", null, cv)
    }

    fun updateLocalDownload(
        id: Long,
        title: String? = null,
        progress: Int? = null,
        status: String? = null,
        filePath: String? = null,
        errorMsg: String? = null
    ) {
        val cv = ContentValues()
        if (title != null) cv.put("title", title)
        if (progress != null) cv.put("progress", progress)
        if (status != null) cv.put("status", status)
        if (filePath != null) cv.put("file_path", filePath)
        if (errorMsg != null) cv.put("error_msg", errorMsg)
        writableDatabase.update("local_downloads", cv, "id=?", arrayOf(id.toString()))
    }

    fun getAllLocalDownloads(): List<LocalDownload> {
        val out = mutableListOf<LocalDownload>()
        readableDatabase.rawQuery("SELECT * FROM local_downloads ORDER BY id DESC LIMIT 100", null).use { c ->
            while (c.moveToNext()) {
                out.add(
                    LocalDownload(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        title = c.getString(c.getColumnIndexOrThrow("title")),
                        url = c.getString(c.getColumnIndexOrThrow("url")),
                        format = c.getString(c.getColumnIndexOrThrow("format")),
                        filePath = c.getString(c.getColumnIndexOrThrow("file_path")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        progress = c.getInt(c.getColumnIndexOrThrow("progress")),
                        errorMsg = c.getString(c.getColumnIndexOrThrow("error_msg")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    fun deleteLocalDownload(id: Long) {
        writableDatabase.delete("local_downloads", "id=?", arrayOf(id.toString()))
    }

    fun clearFailedDownloads() {
        writableDatabase.delete("local_downloads", "status='failed'", null)
    }

    private fun nowIso(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
}
