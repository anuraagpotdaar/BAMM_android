package com.example.arcoredemo.bamm

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** SQLite-backed key->float store for editor-tuned transform values. */
class TransformStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE $TABLE ($COL_KEY TEXT PRIMARY KEY, $COL_VALUE REAL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE")
        onCreate(db)
    }

    fun save(values: Map<String, Float>) {
        if (values.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((k, v) in values) {
                val cv = ContentValues().apply {
                    put(COL_KEY, k)
                    put(COL_VALUE, v)
                }
                db.insertWithOnConflict(TABLE, null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun load(): Map<String, Float> {
        val out = mutableMapOf<String, Float>()
        readableDatabase.rawQuery("SELECT $COL_KEY, $COL_VALUE FROM $TABLE", null).use { c ->
            while (c.moveToNext()) {
                out[c.getString(0)] = c.getFloat(1)
            }
        }
        return out
    }

    private companion object {
        const val DB_NAME = "transforms.db"
        const val DB_VERSION = 1
        const val TABLE = "transforms"
        const val COL_KEY = "key"
        const val COL_VALUE = "value"
    }
}
