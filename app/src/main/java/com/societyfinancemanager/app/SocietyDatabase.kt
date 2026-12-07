
package com.societyfinancemanager.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Society(
    val id: Long,
    val name: String,
    val registrationNumber: String,
    val address: String
)

class SocietyDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "society_manager.db"
        private const val DATABASE_VERSION = 1

        private const val TABLE_SOCIETIES = "societies"
        private const val COLUMN_ID = "id"
        private const val COLUMN_NAME = "name"
        private const val COLUMN_REGISTRATION = "registration_number"
        private const val COLUMN_ADDRESS = "address"
        private const val COLUMN_CREATED_AT = "created_at"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SOCIETIES (
                $COLUMN_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COLUMN_NAME TEXT NOT NULL,
                $COLUMN_REGISTRATION TEXT NOT NULL DEFAULT '',
                $COLUMN_ADDRESS TEXT NOT NULL DEFAULT '',
                $COLUMN_CREATED_AT INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int
    ) {
        // Database upgrades will be handled through migrations.
    }

    fun addSociety(
        name: String,
        registrationNumber: String,
        address: String
    ): Long {
        require(name.isNotBlank()) { "Society name is required" }

        val values = ContentValues().apply {
            put(COLUMN_NAME, name.trim())
            put(COLUMN_REGISTRATION, registrationNumber.trim())
            put(COLUMN_ADDRESS, address.trim())
            put(COLUMN_CREATED_AT, System.currentTimeMillis())
        }

        return writableDatabase.insertOrThrow(
            TABLE_SOCIETIES,
            null,
            values
        )
    }

    fun getAllSocieties(): List<Society> {
        val societies = mutableListOf<Society>()

        readableDatabase.query(
            TABLE_SOCIETIES,
            arrayOf(
                COLUMN_ID,
                COLUMN_NAME,
                COLUMN_REGISTRATION,
                COLUMN_ADDRESS
            ),
            null,
            null,
            null,
            null,
            "$COLUMN_NAME COLLATE NOCASE ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                societies.add(
                    Society(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        registrationNumber = cursor.getString(2),
                        address = cursor.getString(3)
                    )
                )
            }
        }

        return societies
    }

    fun updateSociety(society: Society): Int {
        require(society.name.isNotBlank()) {
            "Society name is required"
        }

        val values = ContentValues().apply {
            put(COLUMN_NAME, society.name.trim())
            put(COLUMN_REGISTRATION, society.registrationNumber.trim())
            put(COLUMN_ADDRESS, society.address.trim())
        }

        return writableDatabase.update(
            TABLE_SOCIETIES,
            values,
            "$COLUMN_ID = ?",
            arrayOf(society.id.toString())
        )
    }

    fun deleteSociety(id: Long): Int {
        return writableDatabase.delete(
            TABLE_SOCIETIES,
            "$COLUMN_ID = ?",
            arrayOf(id.toString())
        )
    }
}

