package com.societyfinancemanager.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Encrypted database backup/restore.
 *
 * Backups are generated from a SQLite VACUUM INTO snapshot so committed data is
 * captured consistently, including WAL content. Restore is staged and applied
 * only on the next cold app start, after Android has released all database handles.
 */
internal object EncryptedDatabaseBackup {
    private const val DATABASE_NAME = "society_manager.db"
    private const val PENDING_RESTORE_NAME = "society_manager.restore.pending"
    private const val MAX_BACKUP_BYTES = 256 * 1024 * 1024
    private const val CURRENT_SCHEMA_VERSION = 12

    fun createBackup(context: Context, destination: Uri, password: CharArray) {
        val databaseFile = context.getDatabasePath(DATABASE_NAME)
        require(databaseFile.isFile) { "No Society Finance Manager database exists yet." }
        val snapshot = File(context.cacheDir, "society-manager-backup-${System.nanoTime()}.db")
        try {
            snapshot.delete()
            val db = SQLiteDatabase.openDatabase(databaseFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
                val escapedPath = snapshot.absolutePath.replace("'", "''")
                db.execSQL("VACUUM INTO '$escapedPath'")
            } finally {
                db.close()
            }
            validateDatabase(snapshot)
            require(snapshot.length() in 1..MAX_BACKUP_BYTES.toLong()) { "Database backup is empty or too large." }
            val plain = snapshot.readBytes()
            val encrypted = EncryptedBackupCodec.encrypt(plain, password)
            context.contentResolver.openOutputStream(destination, "w")?.use { it.write(encrypted) }
                ?: throw IllegalStateException("Could not open the selected backup destination.")
            encrypted.fill(0)
            plain.fill(0)
        } finally {
            snapshot.delete()
        }
    }

    /**
     * Decrypts and validates a selected backup, then stages it for installation
     * after the user force-stops and reopens the app. No live database is replaced
     * while database helpers may still be open.
     */
    fun stageRestore(context: Context, source: Uri, password: CharArray) {
        val encrypted = context.contentResolver.openInputStream(source)?.use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                total = Math.addExact(total, count)
                require(total <= MAX_BACKUP_BYTES + 128) { "Backup file is too large." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: throw IllegalStateException("Could not read the selected backup file.")

        val plain = EncryptedBackupCodec.decrypt(encrypted, password)
        encrypted.fill(0)
        require(plain.size in 1..MAX_BACKUP_BYTES) { "Backup file is empty or too large." }
        val staged = File(context.filesDir, PENDING_RESTORE_NAME)
        val temporary = File(context.filesDir, "$PENDING_RESTORE_NAME.tmp")
        try {
            FileOutputStream(temporary).use { it.write(plain); it.fd.sync() }
            validateDatabase(temporary)
            if (staged.exists() && !staged.delete()) {
                throw IllegalStateException("Could not replace the previously staged restore.")
            }
            if (!temporary.renameTo(staged)) {
                throw IllegalStateException("Could not stage the validated backup for restore.")
            }
        } finally {
            plain.fill(0)
            temporary.delete()
        }
    }

    /** Called from Application startup before any screen opens the database. */
    fun applyPendingRestore(context: Context) {
        val staged = File(context.filesDir, PENDING_RESTORE_NAME)
        if (!staged.isFile) return
        validateDatabase(staged)

        val database = context.getDatabasePath(DATABASE_NAME)
        database.parentFile?.let { if (!it.exists() && !it.mkdirs()) error("Cannot access app database directory.") }
        val rollback = File(context.filesDir, "society_manager.restore.rollback")
        val replacement = File(database.parentFile, "${DATABASE_NAME}.restore.tmp")
        val wal = File(database.absolutePath + "-wal")
        val shm = File(database.absolutePath + "-shm")
        try {
            wal.delete()
            shm.delete()
            rollback.delete()
            if (database.exists() && !database.renameTo(rollback)) {
                throw IllegalStateException("Could not safely preserve the current database.")
            }
            if (!staged.copyTo(replacement, overwrite = true).exists() ||
                !replacement.renameTo(database)
            ) {
                throw IllegalStateException("Could not install the restored database.")
            }
            validateDatabase(database)
            staged.delete()
            rollback.delete()
        } catch (error: Exception) {
            database.delete()
            if (rollback.exists()) rollback.renameTo(database)
            throw error
        } finally {
            replacement.delete()
        }
    }

    private fun validateDatabase(file: File) {
        require(file.isFile && file.length() > 0) { "Backup does not contain a database." }
        val db = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val integrity = db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else "missing"
            }
            require(integrity.equals("ok", ignoreCase = true)) { "Database integrity check failed." }

            val version = db.version
            require(version in 1..CURRENT_SCHEMA_VERSION) {
                "Unsupported database schema version: $version."
            }
            val requiredTables = setOf("societies", "loans", "loan_payments", "share_transactions", "audit_log")
            val foundTables = mutableSetOf<String>()
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table'",
                null
            ).use { cursor ->
                while (cursor.moveToNext()) foundTables.add(cursor.getString(0))
            }
            require(foundTables.containsAll(requiredTables)) {
                "This file is not a complete Society Finance Manager database."
            }
        } finally {
            db.close()
        }
    }
}
