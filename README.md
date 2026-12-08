# Society Finance Manager

Offline-first Android application for tracking cooperative-society loans, membership deductions and share capital.

## Build

- Kotlin, Jetpack Compose and Material 3
- Android min SDK 26; target/compile SDK 36
- Java 17
- GitHub Actions builds debug and release variants
- Current app version: 0.77.0 (version code 77)

## Implemented functionality

- Society records and one loan per society.
- Loan records, principal repayments, payment history and dated interest-rate history.
- Daily reducing-balance interest estimate using ACT/365 Fixed and dated rate changes.
- Share and membership transaction ledger.
- Monthly closing-balance share-interest calculator with dated rates.
- Financial-year membership-to-share transfer workflow (April–March).
- Salary deduction versus actual society receipt tracking and partial reconciliation allocations.
- Append-only protections and audit events for selected financial ledger tables, with audit events for society and loan master-record changes.
- AES-256-GCM + PBKDF2-HMAC-SHA256 encrypted backup-payload codec with authenticated decryption tests (codec only; full database backup/restore UI is not yet integrated).
- PDF, CSV and XLSX report export. XLSX values are XML-escaped and invalid XML 1.0 control characters are filtered.
- English and Marathi UI strings in the current screens.

## Important accounting limitations

This version is still under development and must be tested against each society's actual bylaws and statements before use for financial decisions.

- Loan accrued/unpaid interest is an estimate; it is not yet a fully posted, independently reconciled interest receivable ledger.
- Penalties, overdue installment schedules and a complete total-payable calculation are not yet implemented.
- Share-interest calculation can be previewed and posted, but society-specific bylaws, rounding and qualifying-balance rules must be checked before posting.
- Audit immutability currently covers selected ledger tables; a complete correction/reversal workflow and comprehensive audit coverage are still outstanding.
- The live SQLite database is still not encrypted at rest. The encrypted backup codec is not yet wired to a safe database snapshot, file picker, restore flow or recovery verification.
- PDF statement extraction/OCR, correction/reversal UI, full overdue-installment ledger and complete production security hardening are not implemented.
- Reports summarize recorded app transactions; they are not audited financial statements.

## Data safety

Do not use this development build as the sole or authoritative record of real financial transactions. Keep original salary slips, passbooks and society statements. Verify balances independently and export backups before testing.

## GitHub Actions APKs

Open the repository's Actions tab and select the latest successful Build Android APK run. Artifacts include:
- Society-Finance-Manager-debug-apk for testing.
- Society-Finance-Manager-release-apk for the release variant.

A release variant is not necessarily a signed production APK. Configure these repository Actions secrets to sign it:
- ANDROID_KEYSTORE_BASE64: base64-encoded Java keystore file.
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_ALIAS
- ANDROID_KEY_PASSWORD

Keep the keystore and passwords private and securely backed up. Losing the signing key can prevent future updates under the same Android application identity. Verify the downloaded APK signature before distributing it.

## Before production release

Complete and test encrypted local database and backup/restore, statement import/OCR with human review, overdue and accrued-interest ledgers, correction/reversal workflows, database migration tests, device testing, accessibility/localization review, and signed release verification.
