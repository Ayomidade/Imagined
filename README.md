# VELORA

VELORA is a private, single-user, offline personal journal for Android written in Kotlin and Jetpack Compose (Material 3). It has no backend, no account system, and no internet permission. All entries are stored locally in a SQLCipher-encrypted Room database, and the app is protected by a 6-digit PIN and optional biometric unlock.

Note: VELORA was formerly named Ayomidade. The Android package name and application ID (`com.ayomidade.journal.android`), local database filename, and keystore filename conventions remain unchanged for upgrade compatibility.

## Requirements

- Android SDK (compileSdk 36.1, minSdk 26, targetSdk 36)
- JDK 17 (JDK 21 is also supported)
- The included Gradle wrapper (`./gradlew` and `gradle/wrapper/`)

Note: Robolectric unit tests target Android SDK 35 when run on JDK 17 (and SDK 36 on JDK 21 or newer), selected automatically in `app/build.gradle.kts`.

## Building and testing locally

Debug builds require no secrets. On a fresh clone where `debug.keystore` is not yet present, generate a local debug keystore once (it is gitignored):

```bash
keytool -genkeypair -noprompt \
  -keystore debug.keystore \
  -storepass android \
  -alias androiddebugkey \
  -keypass android \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

Then run lint, unit tests, and the debug APK build using the Gradle wrapper:

```bash
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`.

## Backups and restore

Because VELORA has no account system, no backend, and Android Auto Backup disabled, your journal lives only on your phone unless you back it up. Open **Settings > Backup and restore** to create a single `.journalbackup` file that you can save anywhere (such as cloud storage, a USB drive, or another app via Share).

- **Portable and encrypted (format v2):** Each backup starts with a small plain header containing only format and key-derivation parameters (nothing about your entries). Everything after the header is a ZIP archive (containing `manifest.json`, `data.json`, and an `attachments/` folder holding active entry media stored without recompression and verified by SHA-256) encrypted in 1 MB chunks with AES-256-GCM. Every chunk is authenticated so tampering, reordering, or truncation is rejected. Format v1 backups without media continue to restore cleanly.
- **No recovery for forgotten passphrases:** The encryption key is derived solely from the passphrase you choose (using `PBKDF2WithHmacSHA256` with 600,000 iterations and a random 16-byte salt). VELORA never stores your backup passphrase, never ties backups to the Android Keystore, and never sends anything to a server. If you forget the passphrase, the backup file cannot be opened by anyone. There is no recovery.
- **Never exported:** PIN hashes, salts, lockout state, Keystore keys, the database encryption key, the media encryption key, and security settings (biometric and screenshot preferences) are excluded from backups.
- **Restoring safely:** Before applying a restore, VELORA verifies the file, stages media into an encrypted temporary directory (never touching your current files yet), and shows a preview (entry count, tag count, attachment count and size, and date range). You can choose **Merge** (matches by UUID, adds missing entries and attachments, keeps the newer `updatedAt`, never deletes) or **Replace everything** (requires typing `REPLACE` and automatically saves an encrypted safety copy of your entries and media on this device so you can undo the replace once, or delete the safety copy from Settings to free space).

## Photos and voice notes

Each entry can hold up to 6 attachments (photos and voice notes combined). Photos are resized to at most 2048 px on the longest edge, re-encoded to JPEG at 2 MB or less (stripping EXIF metadata such as GPS location and camera tags), and paired with encrypted thumbnails. Voice notes record in mono AAC (44.1 kHz, 64 kbps) up to 2 minutes and 5 MB, with a 15-second warning, pause and resume, and automatic stop-and-save on interruption.

- **Permissions:** Photos from the library use the Android system photo picker (no storage permission). Taking a photo launches the system camera app via `FileProvider` into a private cache file (no `CAMERA` permission). Only `RECORD_AUDIO` is requested, on first tap to record a voice note.
- **Encrypted at rest:** Media files and thumbnails live in app-private `noBackupFilesDir` (excluded from Auto Backup and media scanners). They are encrypted in 64 KB AES-256-GCM chunks using a random 256-bit media key wrapped by the Android Keystore, with per-chunk nonces and AAD binding each chunk to its file UUID, role (media or thumbnail), and offset. Voice notes stream directly through a custom `MediaDataSource` with no plaintext copy written to disk, and thumbnails are held only in an in-memory LRU cache that is cleared whenever the app goes to the background or locks. The full-screen photo viewer has no share or export action.
- **Temporary capture files:** Because Android's system camera and `MediaRecorder` write to a file path, VELORA writes captures only into app-private `cacheDir/camera_temp/` (shared with the chosen camera app via a temporary URI grant) and `cacheDir/audio_temp/` (not exported via `FileProvider`). Immediately after encrypting the attachment (or on cancel, failure, and cold app launch), these files are overwritten with zeroes and deleted. On modern flash storage, wear leveling means overwriting is best-effort and cannot guarantee physical erasure of prior flash blocks.

## Calendar, search, and tags

- **Calendar:** Built with plain Compose (`HorizontalPager` with previous/next controls, a month and year picker, and a **Today** button). Weeks start on Monday by default and can be switched to Sunday in **Settings > Journal**. The grid reads only plain ISO `entryDate` strings (`yyyy-MM-dd`) so days never shift across time zones, and loads each month in one query over a covering index without reading entry bodies. Each day cell shows its entry count and a mood face icon paired with color (the rounded average mood, or an amber ring when a day has no mood). Tapping a day lists its entries (below the grid on phones and in a side pane on expanded screens) with a **Write for this day** button for today and past dates.
- **Search and filters:** Searches titles, bodies, and tag names via the on-device FTS4 index with debounced input, highlighted body snippets, newest-first or oldest-first sorting, and keyset pagination. Filters (tags with **Any** or **All** matching, mood range, date presets or custom range, has photos, and has voice notes) work alone or combined with text. Tapping any tag chip opens Search filtered to that tag. Search history, recent queries, and suggestions are never written to disk; active calendar and search state survives rotation and is cleared whenever the app locks.
- **Tag management:** Reachable from **Settings > Journal > Tags** and from the search filter sheet. Tags can be sorted by name or entry count, renamed (offering to merge if the normalized name matches another tag), merged with automatic deduplication, or deleted (removing the tag from entries while keeping every entry intact). Each change runs in a single transaction, updates `updatedAt` on affected entries, keeps FTS in sync, and stays compatible with Replace and Merge backups (matching tags by UUID first, then by normalized name).

## Release signing and CI

GitHub Actions (`.github/workflows/android.yml`) runs automatically on every push and pull request using JDK 17. It caches Gradle and Robolectric SDK jars, runs `:app:lintDebug`, `:app:testDebugUnitTest`, and `:app:assembleDebug`, and uploads the debug APK as the `debug-apk` artifact.

> **Important warning:** You must use the exact same release keystore for every release of VELORA and back it up safely (for example in a password manager and an encrypted offline backup). Because Android ties app upgrades and private app storage to the signing certificate, losing this keystore or signing a future build with a different key prevents installing updates and forces an uninstall, which permanently erases all journal entries stored on the device. Never commit a keystore or its passwords to Git.

### 1. Create the release keystore once

Generate a single release keystore outside the repository (or anywhere ignored by `.gitignore`, which excludes `*.jks` and `*.keystore`):

```bash
keytool -genkeypair -v \
  -keystore ayomidade-release.jks \
  -storetype PKCS12 \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -alias upload
```

Use a strong password and store the keystore file, alias, and password in a safe backup. With PKCS12, use the same password for both the keystore password and the key password.

### 2. Base64 encode the keystore

Encode the file into a single line with no line breaks for the `KEYSTORE_BASE64` secret:

- **Linux:**
  ```bash
  base64 -w 0 ayomidade-release.jks
  ```
- **macOS:**
  ```bash
  base64 -i ayomidade-release.jks | tr -d '\n'
  ```
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("ayomidade-release.jks"))
  ```

### 3. Add the four GitHub Actions secrets

In your GitHub repository, open **Settings > Secrets and variables > Actions** and add these four repository secrets:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded contents of `ayomidade-release.jks` |
| `KEYSTORE_PASSWORD` | Password used to unlock the keystore |
| `KEY_ALIAS` | Key alias inside the keystore (for example `upload`) |
| `KEY_PASSWORD` | Password for the signing key (same as `KEYSTORE_PASSWORD` for PKCS12) |

During a release job, the workflow decodes `KEYSTORE_BASE64` into a temporary file, maps the credentials to the existing `release` signing config in `app/build.gradle.kts` (renaming the alias on the temporary copy if `KEY_ALIAS` is not `upload`), verifies the APK signature with `apksigner`, uploads the signed APK, and deletes the temporary keystore file.

### 4. Trigger a signed release build

Push a Git tag starting with `v`:

```bash
git tag v0.1.0
git push origin v0.1.0
```

Once the `build-and-test` job passes, the `release` job builds a signed APK and uploads it as an artifact named `release-apk-v0.1.0` on the workflow run page.
