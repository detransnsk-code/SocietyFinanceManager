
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

data class AuditEvent(val id: Long, val entityType: String, val entityId: Long, val action: String, val eventDate: String, val details: String, val createdAt: Long)

class SocietyDatabase(context: Context) :
    SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "society_manager.db"
        private const val DATABASE_VERSION = 13

        private const val TABLE_SOCIETIES = "societies"
        private const val COLUMN_ID = "id"
        private const val COLUMN_NAME = "name"
        private const val COLUMN_REGISTRATION = "registration_number"
        private const val COLUMN_ADDRESS = "address"
        private const val COLUMN_CREATED_AT = "created_at"
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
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
        createLoansTable(db)
        createLoanRateHistoryTable(db)
        createLoanPaymentsTable(db)
        createShareTransactionsTable(db)
        createFinancialYearClosingsTable(db)
        createSalaryReconciliationsTable(db)
        createAuditLogAndTriggers(db)
        createLoanRateHistoryAuditTriggers(db)
        createSocietyShareInterestTables(db)
        createMembershipScheduleTables(db)
        createCoreRecordAuditTriggers(db)
    }

    private fun createLoansTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS loans (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL UNIQUE,
                loan_account_number TEXT NOT NULL,
                loan_type TEXT NOT NULL,
                sanction_date TEXT NOT NULL,
                principal_amount_paise INTEGER NOT NULL,
                annual_interest_rate TEXT NOT NULL,
                tenure_months INTEGER NOT NULL,
                monthly_installment_paise INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'ACTIVE',
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID)
                    ON DELETE RESTRICT
            )
            """.trimIndent()
        )
    }

    private fun createLoanPaymentsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS loan_payments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                loan_id INTEGER NOT NULL,
                payment_date TEXT NOT NULL,
                principal_paid_paise INTEGER NOT NULL,
                interest_paid_paise INTEGER NOT NULL DEFAULT 0,
                charges_paid_paise INTEGER NOT NULL DEFAULT 0,
                reference TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY (loan_id) REFERENCES loans(id) ON DELETE RESTRICT,
                CHECK (principal_paid_paise >= 0),
                CHECK (interest_paid_paise >= 0),
                CHECK (charges_paid_paise >= 0),
                CHECK (principal_paid_paise + interest_paid_paise + charges_paid_paise > 0)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_loan_payments_loan_date ON loan_payments(loan_id, payment_date, id)")
    }

    private fun createShareTransactionsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS share_transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                transaction_date TEXT NOT NULL,
                transaction_type TEXT NOT NULL,
                amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
                reference TEXT NOT NULL DEFAULT '',
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                source_loan_id INTEGER,
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID)
                    ON DELETE RESTRICT,
                FOREIGN KEY (source_loan_id) REFERENCES loans(id) ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_share_transactions_society_date ON share_transactions(society_id, transaction_date, id)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_share_transactions_source_loan ON share_transactions(source_loan_id) WHERE source_loan_id IS NOT NULL")
    }

    private fun createLoanRateHistoryTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS loan_rate_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                loan_id INTEGER NOT NULL,
                effective_from TEXT NOT NULL,
                annual_rate_percent TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                UNIQUE(loan_id, effective_from),
                FOREIGN KEY (loan_id) REFERENCES loans(id) ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_loan_rate_history_loan_date ON loan_rate_history(loan_id, effective_from, id)")
    }


    private fun createSocietyShareInterestTables(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS society_share_rate_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                effective_from TEXT NOT NULL,
                annual_rate_percent TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                UNIQUE(society_id, effective_from),
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID) ON DELETE RESTRICT
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_society_share_rate_date ON society_share_rate_history(society_id, effective_from, id)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS share_interest_postings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                financial_year_start INTEGER NOT NULL,
                financial_year_end_exclusive TEXT NOT NULL,
                total_interest_paise INTEGER NOT NULL CHECK(total_interest_paise >= 0),
                posted_at INTEGER NOT NULL,
                UNIQUE(society_id, financial_year_start),
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID) ON DELETE RESTRICT
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_society_share_rate_insert
            AFTER INSERT ON society_share_rate_history BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SHARE_RATE', NEW.id, 'INSERT', NEW.effective_from,
                    'society_id=' || NEW.society_id || '; annual_rate_percent=' || NEW.annual_rate_percent,
                    NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS society_share_rate_no_update
            BEFORE UPDATE ON society_share_rate_history BEGIN
                SELECT RAISE(ABORT, 'Share-interest rate history is append-only. Add a new dated rate.');
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS society_share_rate_no_delete
            BEFORE DELETE ON society_share_rate_history BEGIN
                SELECT RAISE(ABORT, 'Share-interest rate history is append-only.');
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_share_interest_posting_insert
            AFTER INSERT ON share_interest_postings BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SHARE_INTEREST_POSTING', NEW.id, 'INSERT', NEW.financial_year_end_exclusive,
                    'society_id=' || NEW.society_id || '; financial_year_start=' || NEW.financial_year_start ||
                    '; total_interest_paise=' || NEW.total_interest_paise, NEW.posted_at);
            END
        """.trimIndent())
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS share_interest_postings_no_update BEFORE UPDATE ON share_interest_postings BEGIN
            SELECT RAISE(ABORT, 'This posting is append-only.'); END""")
        db.execSQL("""CREATE TRIGGER IF NOT EXISTS share_interest_postings_no_delete BEFORE DELETE ON share_interest_postings BEGIN
            SELECT RAISE(ABORT, 'This posting is append-only.'); END""")
    }

    private fun createLoanRateHistoryAuditTriggers(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_loan_rate_history_insert
            AFTER INSERT ON loan_rate_history BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('LOAN_RATE', NEW.id, 'INSERT', NEW.effective_from,
                    'loan_id=' || NEW.loan_id || '; annual_rate_percent=' || NEW.annual_rate_percent,
                    NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS loan_rate_history_no_update
            BEFORE UPDATE ON loan_rate_history BEGIN
                SELECT RAISE(ABORT, 'Loan rate history is append-only. Add a new dated rate.');
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS loan_rate_history_no_delete
            BEFORE DELETE ON loan_rate_history BEGIN
                SELECT RAISE(ABORT, 'Loan rate history is append-only.');
            END
        """.trimIndent())
    }
    private fun createFinancialYearClosingsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS financial_year_closings (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                financial_year_start INTEGER NOT NULL,
                closing_date TEXT NOT NULL,
                transferred_amount_paise INTEGER NOT NULL CHECK (transferred_amount_paise >= 0),
                created_at INTEGER NOT NULL,
                UNIQUE(society_id, financial_year_start),
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID)
                    ON DELETE RESTRICT
            )
            """.trimIndent()
        )
    }

    private fun createSalaryReconciliationsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS salary_reconciliation_allocations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                salary_transaction_id INTEGER NOT NULL,
                receipt_transaction_id INTEGER NOT NULL,
                amount_paise INTEGER NOT NULL CHECK (amount_paise > 0),
                reconciliation_date TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL,
                FOREIGN KEY (salary_transaction_id) REFERENCES share_transactions(id) ON DELETE RESTRICT,
                FOREIGN KEY (receipt_transaction_id) REFERENCES share_transactions(id) ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_salary_recon_salary ON salary_reconciliation_allocations(salary_transaction_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_salary_recon_receipt ON salary_reconciliation_allocations(receipt_transaction_id)")
    }

    private fun rebuildSalaryReconciliationsWithoutPairUniqueness(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE salary_reconciliation_allocations RENAME TO salary_reconciliation_allocations_old")
        createSalaryReconciliationsTable(db)
        db.execSQL(
            """
            INSERT INTO salary_reconciliation_allocations
                (id, salary_transaction_id, receipt_transaction_id, amount_paise, reconciliation_date, notes, created_at)
            SELECT id, salary_transaction_id, receipt_transaction_id, amount_paise, reconciliation_date, notes, created_at
            FROM salary_reconciliation_allocations_old
            """.trimIndent()
        )
        db.execSQL("DROP TABLE salary_reconciliation_allocations_old")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_salary_recon_salary ON salary_reconciliation_allocations(salary_transaction_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_salary_recon_receipt ON salary_reconciliation_allocations(receipt_transaction_id)")
    }

    private fun createAuditLogAndTriggers(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS audit_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                entity_type TEXT NOT NULL,
                entity_id INTEGER NOT NULL,
                action TEXT NOT NULL,
                event_date TEXT NOT NULL DEFAULT '',
                details TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_audit_log_created ON audit_log(created_at DESC, id DESC)")

        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_share_transaction_insert
            AFTER INSERT ON share_transactions BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SHARE_TRANSACTION', NEW.id, 'INSERT', NEW.transaction_date,
                    'society_id=' || NEW.society_id || '; type=' || NEW.transaction_type ||
                    '; amount_paise=' || NEW.amount_paise || '; reference=' || NEW.reference,
                    NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_loan_payment_insert
            AFTER INSERT ON loan_payments BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('LOAN_PAYMENT', NEW.id, 'INSERT', NEW.payment_date,
                    'loan_id=' || NEW.loan_id || '; principal_paise=' || NEW.principal_paid_paise ||
                    '; interest_paise=' || NEW.interest_paid_paise || '; charges_paise=' || NEW.charges_paid_paise,
                    NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_salary_reconciliation_insert
            AFTER INSERT ON salary_reconciliation_allocations BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SALARY_RECONCILIATION', NEW.id, 'INSERT', NEW.reconciliation_date,
                    'salary_transaction_id=' || NEW.salary_transaction_id ||
                    '; receipt_transaction_id=' || NEW.receipt_transaction_id ||
                    '; amount_paise=' || NEW.amount_paise,
                    NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_financial_year_close_insert
            AFTER INSERT ON financial_year_closings BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('FINANCIAL_YEAR_CLOSE', NEW.id, 'INSERT', NEW.closing_date,
                    'society_id=' || NEW.society_id || '; financial_year_start=' ||
                    NEW.financial_year_start || '; transferred_paise=' || NEW.transferred_amount_paise,
                    NEW.created_at);
            END
        """.trimIndent())

        val appendOnlyTables = listOf(
            "share_transactions", "loan_payments",
            "salary_reconciliation_allocations", "financial_year_closings", "audit_log"
        )
        appendOnlyTables.forEach { table ->
            db.execSQL("""
                CREATE TRIGGER IF NOT EXISTS ${table}_no_update
                BEFORE UPDATE ON $table BEGIN
                    SELECT RAISE(ABORT, 'This record is append-only. Add a correcting adjustment instead.');
                END
            """.trimIndent())
            db.execSQL("""
                CREATE TRIGGER IF NOT EXISTS ${table}_no_delete
                BEFORE DELETE ON $table BEGIN
                    SELECT RAISE(ABORT, 'This record is append-only and cannot be deleted.');
                END
            """.trimIndent())
        }
    }

    private fun createCoreRecordAuditTriggers(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_society_insert
            AFTER INSERT ON societies BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SOCIETY', NEW.id, 'INSERT', '', 'name=' || NEW.name ||
                    '; registration=' || NEW.registration_number, NEW.created_at);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_society_update
            AFTER UPDATE ON societies BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SOCIETY', NEW.id, 'UPDATE', '',
                    'name=' || OLD.name || ' -> ' || NEW.name ||
                    '; registration=' || OLD.registration_number || ' -> ' || NEW.registration_number,
                    CAST(strftime('%s','now') AS INTEGER) * 1000);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_society_delete
            AFTER DELETE ON societies BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('SOCIETY', OLD.id, 'DELETE', '', 'name=' || OLD.name,
                    CAST(strftime('%s','now') AS INTEGER) * 1000);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_loan_insert
            AFTER INSERT ON loans BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('LOAN', NEW.id, 'INSERT', NEW.sanction_date,
                    'society_id=' || NEW.society_id || '; principal_paise=' || NEW.principal_amount_paise ||
                    '; rate=' || NEW.annual_interest_rate, CAST(strftime('%s','now') AS INTEGER) * 1000);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_loan_update
            AFTER UPDATE ON loans BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('LOAN', NEW.id, 'UPDATE', NEW.sanction_date,
                    'status=' || OLD.status || ' -> ' || NEW.status ||
                    '; account=' || OLD.loan_account_number || ' -> ' || NEW.loan_account_number,
                    CAST(strftime('%s','now') AS INTEGER) * 1000);
            END
        """.trimIndent())
        db.execSQL("""
            CREATE TRIGGER IF NOT EXISTS audit_loan_delete
            AFTER DELETE ON loans BEGIN
                INSERT INTO audit_log(entity_type, entity_id, action, event_date, details, created_at)
                VALUES('LOAN', OLD.id, 'DELETE', OLD.sanction_date,
                    'society_id=' || OLD.society_id || '; principal_paise=' || OLD.principal_amount_paise,
                    CAST(strftime('%s','now') AS INTEGER) * 1000);
            END
        """.trimIndent())
    }


    private fun createMembershipScheduleTables(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS membership_monthly_amount_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                effective_month TEXT NOT NULL,
                amount_paise INTEGER NOT NULL CHECK(amount_paise > 0),
                created_at INTEGER NOT NULL,
                UNIQUE(society_id, effective_month),
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID) ON DELETE RESTRICT
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_membership_amount_history ON membership_monthly_amount_history(society_id, effective_month)")
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS membership_monthly_deductions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                society_id INTEGER NOT NULL,
                deduction_month TEXT NOT NULL,
                amount_paise INTEGER NOT NULL CHECK(amount_paise > 0),
                transaction_id INTEGER NOT NULL UNIQUE,
                created_at INTEGER NOT NULL,
                UNIQUE(society_id, deduction_month),
                FOREIGN KEY (society_id) REFERENCES $TABLE_SOCIETIES($COLUMN_ID) ON DELETE RESTRICT,
                FOREIGN KEY (transaction_id) REFERENCES share_transactions(id) ON DELETE RESTRICT
            )
        """.trimIndent())
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int
    ) {
        if (oldVersion < 2) {
            createLoansTable(db)
        }
        if (oldVersion < 3) {
            createLoanPaymentsTable(db)
        }
        if (oldVersion < 4) {
            createShareTransactionsTable(db)
        }
        if (oldVersion < 5) {
            createFinancialYearClosingsTable(db)
        }
        if (oldVersion < 6) {
            createSalaryReconciliationsTable(db)
        } else if (oldVersion < 7) {
            rebuildSalaryReconciliationsWithoutPairUniqueness(db)
        }
        if (oldVersion < 8) {
            createAuditLogAndTriggers(db)
        }
        if (oldVersion < 9) {
            createLoanRateHistoryTable(db)
            db.execSQL("""
                INSERT OR IGNORE INTO loan_rate_history(loan_id, effective_from, annual_rate_percent, created_at)
                SELECT id, sanction_date, annual_interest_rate, CAST(strftime('%s','now') AS INTEGER) * 1000
                FROM loans
            """.trimIndent())
            createLoanRateHistoryAuditTriggers(db)
        }
        if (oldVersion < 10) {
            createSocietyShareInterestTables(db)
        }
        if (oldVersion < 11) {
            createCoreRecordAuditTriggers(db)
        }
        if (oldVersion < 12) {
            db.execSQL("ALTER TABLE share_transactions ADD COLUMN source_loan_id INTEGER REFERENCES loans(id) ON DELETE RESTRICT")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_share_transactions_source_loan ON share_transactions(source_loan_id) WHERE source_loan_id IS NOT NULL")
        }
        if (oldVersion < 13) createMembershipScheduleTables(db)
    }

    fun getRecentAuditEvents(limit: Int = 50): List<AuditEvent> {
        require(limit in 1..500)
        val events = mutableListOf<AuditEvent>()
        readableDatabase.query(
            "audit_log",
            arrayOf("id", "entity_type", "entity_id", "action", "event_date", "details", "created_at"),
            null, null, null, null, "created_at DESC, id DESC", limit.toString()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                events.add(
                    AuditEvent(
                        cursor.getLong(0), cursor.getString(1), cursor.getLong(2),
                        cursor.getString(3), cursor.getString(4), cursor.getString(5),
                        cursor.getLong(6)
                    )
                )
            }
        }
        return events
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

