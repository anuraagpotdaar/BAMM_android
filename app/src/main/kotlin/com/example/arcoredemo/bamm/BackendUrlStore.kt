package com.example.arcoredemo.bamm

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.example.arcoredemo.BuildConfig

enum class BackendModel { MMM, BAMM }

/** LOCAL streams JSON joints; HOSTED returns one-shot BVH. */
enum class BackendMode { LOCAL, HOSTED }

/** SQLite-backed store for backend URLs and recents, keyed by (model, mode). */
object BackendUrlStore {
    private const val MAX_RECENTS = 8
    private const val KEY_MODEL = "current_model"
    private const val KEY_MODE = "current_mode"
    private const val LEGACY_CURRENT = "current_url"
    private const val LEGACY_LOCAL = "current_url_local"
    private const val LEGACY_HOSTED = "current_url_hosted"
    private const val LEGACY_RECENTS = "recent_urls"
    private const val LEGACY_RECENTS_LOCAL = "recent_urls_local"
    private const val LEGACY_RECENTS_HOSTED = "recent_urls_hosted"

    private fun urlKey(model: BackendModel, mode: BackendMode) =
        "url_${model.name.lowercase()}_${mode.name.lowercase()}"

    private fun recentsKey(model: BackendModel, mode: BackendMode) =
        "recents_${model.name.lowercase()}_${mode.name.lowercase()}"

    fun getCurrentModel(context: Context): BackendModel =
        readString(context, KEY_MODEL)?.let {
            runCatching { BackendModel.valueOf(it) }.getOrNull()
        } ?: BackendModel.BAMM

    fun setCurrentModel(context: Context, model: BackendModel) {
        Helper(context).writableDatabase.upsert(KEY_MODEL, model.name)
    }

    fun getCurrentMode(context: Context): BackendMode =
        readString(context, KEY_MODE)?.let {
            runCatching { BackendMode.valueOf(it) }.getOrNull()
        } ?: BackendMode.LOCAL

    fun setCurrentMode(context: Context, mode: BackendMode) {
        Helper(context).writableDatabase.upsert(KEY_MODE, mode.name)
    }

    fun getCurrent(context: Context, model: BackendModel, mode: BackendMode): String {
        readString(context, urlKey(model, mode))?.takeIf { it.isNotBlank() }?.let { return it }
        if (model == BackendModel.BAMM) {
            val legacy = when (mode) {
                BackendMode.LOCAL -> readString(context, LEGACY_LOCAL)
                    ?: readString(context, LEGACY_CURRENT)
                BackendMode.HOSTED -> readString(context, LEGACY_HOSTED)
            }
            legacy?.takeIf { it.isNotBlank() }?.let { return it }
            if (mode == BackendMode.LOCAL) return BuildConfig.BAMM_BACKEND_URL
        }
        return ""
    }

    fun getRecents(context: Context, model: BackendModel, mode: BackendMode): List<String> {
        readString(context, recentsKey(model, mode))?.takeIf { it.isNotBlank() }?.let { raw ->
            return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        }
        if (model == BackendModel.BAMM) {
            val legacy = when (mode) {
                BackendMode.LOCAL -> readString(context, LEGACY_RECENTS_LOCAL)
                    ?: readString(context, LEGACY_RECENTS)
                BackendMode.HOSTED -> readString(context, LEGACY_RECENTS_HOSTED)
            }
            return legacy?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        }
        return emptyList()
    }

    fun setCurrent(
        context: Context,
        model: BackendModel,
        mode: BackendMode,
        url: String,
    ) {
        val cleaned = normalize(url) ?: return
        val updated = (listOf(cleaned) + getRecents(context, model, mode).filter { it != cleaned })
            .take(MAX_RECENTS)
        val db = Helper(context).writableDatabase
        db.beginTransaction()
        try {
            db.upsert(urlKey(model, mode), cleaned)
            db.upsert(recentsKey(model, mode), updated.joinToString("\n"))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun normalize(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        return trimmed
    }

    private fun readString(context: Context, key: String): String? {
        Helper(context).readableDatabase.rawQuery(
            "SELECT value FROM settings WHERE key = ?", arrayOf(key),
        ).use { c -> if (c.moveToFirst()) return c.getString(0) }
        return null
    }

    private fun SQLiteDatabase.upsert(key: String, value: String) {
        val cv = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        insertWithOnConflict("settings", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    private class Helper(context: Context) :
        SQLiteOpenHelper(context, "bamm.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            db.execSQL("DROP TABLE IF EXISTS settings")
            onCreate(db)
        }
    }
}
