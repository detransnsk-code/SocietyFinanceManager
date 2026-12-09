package com.societyfinancemanager.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.FileOutputStream

/**
 * Password-encrypted backup and staged database restore.
 *
 * The plaintext staged database is kept only in app-private internal storage.
 * It must be replaced by an encrypted-at-rest staging design before this feature
 * is considered a complete security boundary.
 */
internal object EncryptedDatabaseBackup {
    private const val TAG = "EncryptedDatabaseBackup"
    private const val DATABASE_NAME = "society_manager.db"
    private const val PENDING_RESTORE_NAME = "society_manager.restore.pending"
    private const val MAX_BACKUP_BYTES = 256 * 1024 * 1024
    private const val CURRENT_SCHEMA_VERSION = 13

    fun createBackup(context: Context, destination: Uri, password: CharArray) {
        val databaseFile = context.getDatabasePath(DATABASE_NAME)
        require(databaseFile.isFile) { "No Society Finance Manager database exists yet." }
        val snapshot = File(context.cacheDir, "society-manager-backup-${System.nanoTime()}.db")
        var plain: ByteArray? = null
        var encrypted: ByteArray? = null
        try {
            snapshot.delete()
            val db = SQLiteDatabase.openDatabase(databaseFile.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
            try {
                db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { cursor ->
                    require(cursor.moveToFirst()) { "Could not checkpoint the database before backup." }
                    require(cursor.getInt(0) == 0) { "Database is busy; close other screens and retry the backup." }
                }
                val escapedPath = snapshot.absolutePath.replace("'", "''")
                db.execSQL("VACUUM INTO '$escapedPath'")
            } finally {
                db.close()
            }
            validateDatabase(snapshot)
            require(snapshot.length() in 1..MAX_BACKUP_BYTES.toLong()) {
                "Database backup is empty or too large."
            }
            plain = snapshot.readBytes()
            encrypted = EncryptedBackupCodec.encrypt(plain, password)
            context.contentResolver.openOutputStream(destination, "w")?.use { it.write(encrypted) }
                ?: throw IllegalStateException("Could not open the selected backup destination.")
        } finally {
            plain?.fill(0)
            encrypted?.fill(0)
            snapshot.delete()
        }
    }

    /**
     * Validates a backup before staging. Restore is installed only at next process
     * startup, before the activity creates any database helper.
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

        var plain: ByteArray? = null
        val staged = File(context.filesDir, PENDING_RESTORE_NAME)
        val temporary = File(context.filesDir, "$PENDING_RESTORE_NAME.tmp")
        try {
            plain = EncryptedBackupCodec.decrypt(encrypted, password)
            require(plain.size in 1..MAX_BACKUP_BYTES) { "Backup file is empty or too large." }
            FileOutputStream(temporary).use { it.write(plain); it.fd.sync() }
            validateDatabase(temporary)
            if (staged.exists() && !staged.delete()) {
                throw IllegalStateException("Could not replace the previously staged restore.")
            }
            if (!temporary.renameTo(staged)) {
                throw IllegalStateException("Could not stage the validated backup for restore.")
            }
        } finally {
            encrypted.fill(0)
            plain?.fill(0)
            temporary.delete()
        }
    }

    /**
     * Returns null on success/no pending restore, or a user-safe error message.
     * Never crashes app startup. A rollback file is recovered before a new attempt.
     */
    fun applyPendingRestore(context: Context): String? {
        val staged = File(context.filesDir, PENDING_RESTORE_NAME)
        val database = context.getDatabasePath(DATABASE_NAME)
        val rollback = File(context.filesDir, "society_manager.restore.rollback")
        val replacement = File(database.parentFile, "${DATABASE_NAME}.restore.tmp")
        val wal = File(database.absolutePath + "-wal")
        val shm = File(database.absolutePath + "-shm")

        try {
            recoverInterruptedRestore(database, rollback)
            if (!staged.isFile) return null
            validateDatabase(staged)
            database.parentFile?.let {
                if (!it.exists() && !it.mkdirs()) error("Cannot access app database directory.")
            }

            // At this point app startup has not created any SocietyDatabase helper.
            require(!wal.exists() || wal.delete()) { "Could not remove the old database WAL file." }
            require(!shm.exists() || shm.delete()) { "Could not remove the old database shared-memory file." }

            val hadOriginal = database.exists()
            if (hadOriginal && !database.renameTo(rollback)) {
                throw IllegalStateException("Could not safely preserve the current database.")
            }

            try {
                staged.copyTo(replacement, overwrite = true)
                FileOutputStream(replacement, true).use { it.fd.sync() }
                if (!replacement.renameTo(database)) {
                    throw IllegalStateException("Could not install the restored database.")
                }
                validateDatabase(database)
                require(staged.delete()) { "Restored database installed, but the pending backup marker could not be removed." }
                rollback.delete()
            } catch (error: Exception) {
                database.delete()
                if (rollback.exists() && !rollback.renameTo(database)) {
                    Log.e(TAG, "Restore failed and rollback could not be renamed; rollback file retained.", error)
                }
                throw error
            }
            return null
        } catch (error: Exception) {
            Log.e(TAG, "Pending database restore was not applied.", error)
            return error.message ?: "Restore could not be completed. Your existing database was preserved where possible."
        } finally {
            replacement.delete()
        }
    }

    private fun recoverInterruptedRestore(database: File, rollback: File) {
        if (!rollback.exists()) return
        if (!database.exists()) {
            if (!rollback.renameTo(database)) {
                throw IllegalStateException("An interrupted restore was found, but the previous database could not be recovered.")
            }
            return
        }
        val currentIsValid = runCatching { validateDatabase(database) }.isSuccess
        if (currentIsValid) {
            rollback.delete()
        } else {
            database.delete()
            if (!rollback.renameTo(database)) {
                throw IllegalStateException("The current database is invalid and the previous database could not be recovered.")
            }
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
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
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
