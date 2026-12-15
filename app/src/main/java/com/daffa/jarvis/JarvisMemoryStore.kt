package com.daffa.jarvis

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.provider.OpenableColumns
import java.security.MessageDigest
import java.util.Locale

data class JarvisMemoryItem(
    val id: Long,
    val title: String,
    val body: String,
    val mediaType: String,
    val mimeType: String,
    val uri: String,
    val createdAt: Long
)

private class JarvisPersonalMemoryDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "jarvis_personal_memory.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                body TEXT NOT NULL,
                media_type TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                media_uri TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                dedupe_key TEXT NOT NULL UNIQUE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX memories_created ON memories(created_at DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
}

/**
 * Persistent, user-directed memory. Media is referenced through a persisted
 * Storage Access Framework URI; the app does not silently scan the device.
 */
object JarvisMemoryStore {
    fun saveText(context: Context, title: String, body: String): Boolean {
        val cleanBody = body.trim().take(4000)
        if (cleanBody.isBlank()) return false
        return insert(
            context = context,
            title = title.trim().ifBlank { cleanBody.take(80) }.take(160),
            body = cleanBody,
            mediaType = "text",
            mimeType = "text/plain",
            uri = ""
        )
    }

    fun saveMedia(context: Context, uri: Uri, caption: String): Boolean {
        val resolver = context.contentResolver
        return try {
            try {
                resolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Some document providers issue a temporary URI grant only.
            } catch (_: IllegalArgumentException) {
                // Provider does not support persisted grants.
            }

            val mime = resolver.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty().ifBlank { "Lampiran tersimpan" }
            val mediaType = when {
                mime.startsWith("image/") -> "image"
                mime.startsWith("audio/") -> "audio"
                mime.startsWith("video/") -> "video"
                mime == "application/pdf" -> "document"
                else -> "file"
            }
            val note = caption.trim().take(2500)
            val body = buildString {
                append("Lampiran $mediaType: $name")
                if (note.isNotBlank()) append("\nCatatan pengguna: $note")
                else append("\nBelum ada deskripsi isi dari pengguna.")
            }
            insert(context, name, body, mediaType, mime, uri.toString())
        } catch (_: Exception) {
            false
        }
    }

    private fun insert(
        context: Context,
        title: String,
        body: String,
        mediaType: String,
        mimeType: String,
        uri: String
    ): Boolean {
        val dbHelper = JarvisPersonalMemoryDatabase(context)
        return try {
            val now = System.currentTimeMillis()
            val values = ContentValues().apply {
                put("title", title.take(160))
                put("body", body.take(4000))
                put("media_type", mediaType)
                put("mime_type", mimeType)
                put("media_uri", uri)
                put("created_at", now)
                put("dedupe_key", sha256("$mediaType|$title|$body|$uri"))
            }
            dbHelper.writableDatabase.insertWithOnConflict(
                "memories", null, values, SQLiteDatabase.CONFLICT_IGNORE
            ) != -1L
        } catch (_: Exception) {
            false
        } finally {
            dbHelper.close()
        }
    }

    fun count(context: Context): Int {
        val helper = JarvisPersonalMemoryDatabase(context)
        return try {
            helper.readableDatabase.rawQuery("SELECT COUNT(*) FROM memories", null).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (_: Exception) {
            0
        } finally {
            helper.close()
        }
    }

    fun recent(context: Context, limit: Int = 20): List<JarvisMemoryItem> {
        val helper = JarvisPersonalMemoryDatabase(context)
        return try {
            helper.readableDatabase.rawQuery(
                "SELECT id,title,body,media_type,mime_type,media_uri,created_at FROM memories ORDER BY created_at DESC LIMIT ?",
                arrayOf(limit.coerceIn(1, 100).toString())
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(
                        JarvisMemoryItem(
                            cursor.getLong(0), cursor.getString(1).orEmpty(),
                            cursor.getString(2).orEmpty(), cursor.getString(3).orEmpty(),
                            cursor.getString(4).orEmpty(), cursor.getString(5).orEmpty(),
                            cursor.getLong(6)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            helper.close()
        }
    }

    fun buildRelevantContext(context: Context, query: String): String {
        val all = recent(context, 100)
        if (all.isEmpty()) return ""
        val tokens = words(query)
        val ranked = all.map { item ->
            val searchable = (item.title + " " + item.body + " " + item.mediaType).lowercase(Locale.ROOT)
            val score = tokens.count { it.length >= 3 && searchable.contains(it) }
            item to score
        }
        val selected = ranked.filter { it.second > 0 }.sortedWith(
            compareByDescending<Pair<JarvisMemoryItem, Int>> { it.second }
                .thenByDescending { it.first.createdAt }
        ).take(8).ifEmpty { ranked.take(4) }
        return selected.joinToString("\n\n") { (item, _) ->
            val kind = when (item.mediaType) {
                "image" -> "Gambar tersimpan"
                "audio" -> "Audio tersimpan"
                "video" -> "Video tersimpan"
                "document" -> "Dokumen tersimpan"
                else -> "Memori teks"
            }
            "[$kind] ${item.title}:\n${item.body}".take(1300)
        }.take(6500)
    }

    fun clear(context: Context) {
        val helper = JarvisPersonalMemoryDatabase(context)
        try {
            helper.writableDatabase.delete("memories", null, null)
        } catch (_: Exception) {
        } finally {
            helper.close()
        }
    }

    private fun words(value: String): Set<String> = value.lowercase(Locale.ROOT)
        .split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length >= 3 }
        .toSet()

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
