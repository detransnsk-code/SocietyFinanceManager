# Society Finance Manager

Starter Android project for an offline-first cooperative society finance application.

## Current contents
- Kotlin + Jetpack Compose application shell
- English/Marathi language toggle
- Dashboard and navigation placeholders
- GitHub Actions workflow for cloud APK builds

## Important
This is a starter UI only. It does not yet contain real member records, loan calculations,
PDF extraction, accounting ledgers, encrypted database storage, or production security.
Do not use it to store real financial data yet.

## Cloud APK build
1. Create a GitHub repository.
2. Upload the contents of this folder to the repository root.
3. Open the repository's Actions tab.
4. Enable GitHub Actions if prompted.
5. Run the workflow named "Build Android APK" using Run workflow,
   or push a commit to the main branch.
6. Open the completed workflow run and download the
   `Society-Finance-Manager-debug-apk` artifact.

The workflow produces a debug APK for testing, not a signed production release.
