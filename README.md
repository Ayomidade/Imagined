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

### Debug and release side-by-side install

Debug builds set `applicationIdSuffix = ".debug"`, `versionNameSuffix = "-debug"`, and the launcher label `Velora Debug` (via `app/src/debug/res/values/strings.xml`), while release builds keep `applicationId = "com.ayomidade.journal.android"` and the launcher label `Velora`. You can install both side by side without signing-key conflicts or shared app storage. The `FileProvider` authority (`${applicationId}.fileprovider`), notification channels, widget provider, and static launcher shortcuts (`app/src/debug/res/xml/shortcuts.xml` vs `app/src/main/res/xml/shortcuts.xml`) all resolve cleanly for each build type.

## Backups and restore

Because VELORA has no account system, no backend, and Android Auto Backup disabled, your journal lives only on your phone unless you back it up. Open **Settings > Backup and restore** to create a single `.journalbackup` file that you can save anywhere (such as cloud storage, a USB drive, or another app via Share).

- **Portable and encrypted (format v4):** Each backup starts with a small plain header containing only format and key-derivation parameters (nothing about your entries). Everything after the header is a ZIP archive (containing `manifest.json`, `data.json`, and an `attachments/` folder holding active entry media stored without recompression and verified by SHA-256) encrypted in 1 MB chunks with AES-256-GCM. Every chunk is authenticated so tampering, reordering, or truncation is rejected. Format v3 added pinned timestamps (`pinnedAt`), custom templates (with `templateCount` in the manifest), and non-security preferences (theme, dynamic color, week start, timeline card toggles, and reminder schedules). Format v4 adds the `hidden` flag for private vault entries. Format v1, v2, and v3 backups continue to restore cleanly, and backups from format versions newer than 4 are rejected with a clear message.
- **No recovery for forgotten passphrases:** The encryption key is derived solely from the passphrase you choose (using `PBKDF2WithHmacSHA256` with 600,000 iterations and a random 16-byte salt). Backups are never tied to the Android Keystore and nothing is ever sent to a server. By default, VELORA does not store your backup passphrase; if you forget it, the backup file cannot be opened by anyone. Only if you explicitly turn on **Remember my backup passphrase on this phone** for unattended automatic backups is a copy stored on-device (wrapped by a dedicated non-exportable Android Keystore AES-256-GCM key under `noBackupFilesDir`, removable at any time, and never included in backups or exports).
- **Never exported:** Main and vault PIN hashes, salts, lockout state, Keystore keys, the database encryption key, the media encryption key, any remembered automatic-backup passphrase, saved `backup_destinations` URIs, security settings (biometric and screenshot preferences), notification permission state, automatic-backup schedule settings, and local-only derived reminder/health cache fields are excluded from backups.
- **Restoring safely:** Before applying a restore, VELORA verifies the file (opened from any Storage Access Framework source, including local folders, USB drives, or cloud storage apps), stages media into an encrypted temporary directory (never touching your current files yet), and shows a preview (entry count, tag count, attachment count and size, and date range). You can choose **Merge** (matches entries, tags, attachments, and templates by UUID, adds missing items, keeps the newer `updatedAt`, never deletes; if combined pinned entries exceed 5, all stay visible and adding new pins waits until the count drops below 5) or **Replace everything** (requires typing `REPLACE` and automatically saves an encrypted safety copy of your entries, templates, preferences, and media on this device so you can undo the replace once, or delete the safety copy from Settings to free space). Restored private vault entries stay hidden until you set a new vault PIN on the device. Existing `backup_destinations` rows stay untouched across restores.

### Backup destinations, cloud apps, and backup health

VELORA stays strictly offline: it declares **no `INTERNET` permission** and strips `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` from the merged manifest using `tools:node="remove"`. It includes no cloud SDKs, no Google Play Services, and no accounts. Cloud backups work exclusively through Android's Storage Access Framework (SAF) and the system share sheet, so whichever cloud app you already use (Google Drive, OneDrive, Dropbox, MEGA, or another provider in the system picker) uploads the already-encrypted file whenever your phone is online.

Open **Settings > Backup and restore > Backup health** to manage destinations and check protection status:

- **Three destination types:**
  - **Local folder:** Picked with `ACTION_OPEN_DOCUMENT_TREE` (with persistable URI permission). Intended for folders on internal storage or an SD card. Each run writes a dated `.journalbackup` file and keeps the newest `N` (default `5`, configurable from `1` to `20`). Rotation deletes **only** files that both match VELORA's filename pattern and pass backup header validation; unrelated files and unreadable files are never touched.
  - **Cloud file:** Linked with `ACTION_CREATE_DOCUMENT` (folder picking is intentionally not used for cloud apps). Persistable permission is taken and each backup overwrites that single file (`"wt"`), which is then handed to your cloud app ("Handed to your cloud app. It uploads when your phone is online."). Before overwriting, VELORA keeps a bounded (up to 128 MB) rollback copy in app cache whenever the provider lets it read the prior file, restoring it on mid-write failure, cancellation, or read-back mismatch. If permission is lost or the provider rejects overwrite, the destination is marked **Needs attention** and prompts you to pick it again.
  - **Share once:** Sends a single encrypted `.journalbackup` through the system share sheet (`ACTION_SEND`) via `FileProvider` and removes the temporary cached copy when the share sheet returns (and again on cold start cleanup).
- **Honest status and read-back verification:** Every destination run stages and decrypt-verifies the full encrypted archive once in app cache (checking free space first), then copies it to each enabled destination and reads the copy back to verify its exact byte length and SHA-256 checksum. Each destination shows **Verified**, **Saved but not verified** (when a provider refuses read-back after writing), **Failed**, **Needs attention**, or **Never run**. Cancelling mid-run cleans up the staging file and any newly created partial folder file.
- **Health summary and dry-run test:** The screen reports **Protected** (an enabled local folder and an enabled cloud file both succeeded within the last 7 days), **Partly protected** (at least one recent backup within 7 days), or **Not protected** (none within 7 days), alongside a copy summary (**On this phone**, **In a folder**, **In your cloud app**). The Home timeline backup reminder card follows this same health status and surfaces immediately when any destination needs attention. Tap **Test a backup** to pick any `.journalbackup` file, enter its passphrase, and verify every encrypted chunk and attachment SHA-256 without changing your database, preferences, media files, or staging directory.

### Automatic backups

Open **Settings > Backup and restore > Automatic backups** to schedule **Daily**, **Weekly**, or **After N new entries** (1 to 50), with an optional **Only while charging** constraint.

- **Single added runtime dependency:** Automatic scheduling uses `androidx.work:work-runtime-ktx` (`2.10.1`) so jobs respect Android Doze mode, survive reboots, and retry transient failures with exponential backoff. Work requests always set `NetworkType.NOT_REQUIRED` so WorkManager never inspects network connectivity.
- **Opt-in remembered passphrase:** By default, scheduled backups run in **reminder-only** mode and post a generic notification prompting you to back up. If you turn on **Remember my backup passphrase on this phone**, VELORA can encrypt unattended backups in the background (including hidden vault entries) using the Keystore-wrapped passphrase in `noBackupFilesDir`. Trade-off: anyone who can use the Keystore of this phone can use the remembered passphrase. You can remove it at any time; doing so overwrites and deletes the file and drops its dedicated Keystore key.
- **Private notifications:** All backup reminders, failure notices, and needs-attention notices use the backup channel with `VISIBILITY_SECRET` and strictly generic wording with no entry content, counts, or file names.

### Privacy proof screen

Open **Settings > Privacy and lock > Privacy** to inspect live facts read directly from Android's `PackageManager`: absence of `INTERNET` and `ACCESS_NETWORK_STATE`, Android Auto Backup disabled (`FLAG_ALLOW_BACKUP == 0`), current screenshot-blocking setting, database encryption, every permission declared by the installed package with a plain-language reason (including `WAKE_LOCK` added by WorkManager and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` added by AndroidX Core), app version, and the signing certificate SHA-256 fingerprint (with copy). The screen also states honest limits: plain Markdown and PDF exports are not encrypted, and other apps on the phone can still use the internet.

## Photos and voice notes

Each entry can hold up to 6 attachments (photos and voice notes combined). Photos are resized to at most 2048 px on the longest edge, re-encoded to JPEG at 2 MB or less (stripping EXIF metadata such as GPS location and camera tags), and paired with encrypted thumbnails. Voice notes record in mono AAC (44.1 kHz, 64 kbps) up to 2 minutes and 5 MB, with a 15-second warning, pause and resume, and automatic stop-and-save on interruption.

- **Permissions:** Photos from the library use the Android system photo picker (no storage permission). Taking a photo launches the system camera app via `FileProvider` into a private cache file (no `CAMERA` permission). Only `RECORD_AUDIO` is requested, on first tap to record a voice note.
- **Encrypted at rest:** Media files and thumbnails live in app-private `noBackupFilesDir` (excluded from Auto Backup and media scanners). They are encrypted in 64 KB AES-256-GCM chunks using a random 256-bit media key wrapped by the Android Keystore, with per-chunk nonces and AAD binding each chunk to its file UUID, role (media or thumbnail), and offset. Voice notes stream directly through a custom `MediaDataSource` with no plaintext copy written to disk, and thumbnails are held only in an in-memory LRU cache that is cleared whenever the app goes to the background or locks. The full-screen photo viewer has no share or export action.
- **Temporary capture files:** Because Android's system camera and `MediaRecorder` write to a file path, VELORA writes captures only into app-private `cacheDir/camera_temp/` (shared with the chosen camera app via a temporary URI grant) and `cacheDir/audio_temp/` (not exported via `FileProvider`). Immediately after encrypting the attachment (or on cancel, failure, and cold app launch), these files are overwritten with zeroes and deleted. On modern flash storage, wear leveling means overwriting is best-effort and cannot guarantee physical erasure of prior flash blocks.

## Calendar, search, and tags

- **Calendar:** Built with plain Compose (`HorizontalPager` with previous/next controls, a month and year picker, and a **Today** button). Weeks start on Monday by default and can be switched to Sunday in **Settings > Journal**. The grid reads only plain ISO `entryDate` strings (`yyyy-MM-dd`) so days never shift across time zones, and loads each month in one query over a covering index without reading entry bodies. Each day cell shows its entry count and a mood face icon paired with color (the rounded average mood, or an amber ring when a day has no mood). Tapping a day lists its entries (below the grid on phones and in a side pane on expanded screens) with a **Write for this day** button for today and past dates.
- **Search and filters:** Searches titles, bodies, and tag names via the on-device FTS4 index with debounced input, highlighted body snippets, newest-first or oldest-first sorting, and keyset pagination. Filters (tags with **Any** or **All** matching, mood range, date presets or custom range, has photos, and has voice notes) work alone or combined with text. Tapping any tag chip opens Search filtered to that tag. Search history, recent queries, and suggestions are never written to disk; active calendar and search state survives rotation and is cleared whenever the app locks.
- **Tag management:** Reachable from **Settings > Journal > Tags** and from the search filter sheet. Tags can be sorted by name or entry count, renamed (offering to merge if the normalized name matches another tag), merged with automatic deduplication, or deleted (removing the tag from entries while keeping every entry intact). Each change runs in a single transaction, updates `updatedAt` on affected entries, keeps FTS in sync, and stays compatible with Replace and Merge backups (matching tags by UUID first, then by normalized name).

## Reminders, reflection, and writing aids

- **Offline reminders:** Configurable in **Settings > Journal > Reminders** for both writing reminders (time of day and chosen weekdays) and overdue backup reminders. Scheduling uses inexact `AlarmManager` alarms (`setAndAllowWhileIdle`, no exact-alarm permission) and automatically reschedules after device reboot, app update, or time/time-zone changes (`RECEIVE_BOOT_COMPLETED`). On Android 13 and newer, `POST_NOTIFICATIONS` is requested only after showing a short explanation when you turn a reminder on. Notifications use `VISIBILITY_SECRET` and generic wording ("Take a minute to write.") with no entry titles, text, counts, or streaks. Tapping a writing reminder opens a new entry after unlock; tapping a backup reminder opens Settings after unlock. To skip writing reminders when you already wrote today without unlocking the encrypted database, DataStore stores only today's ISO date when at least one entry exists for today (no historical dates) alongside the cached total entry count and last backup notification date; these local-only fields are excluded from backups.
- **Pinned entries:** Up to 5 entries can be pinned to the top of the timeline (newest pin first) via swipe right, long-press menu, or the pin action in the detail and editor screens. Swiping left deletes an entry with an undo snackbar. Both pin and unpin actions support undo, and editing or restoring a deleted entry preserves its pinned state.
- **On this day:** Shows a collapsible card on the timeline for earlier entries matching today's plain `CalendarDate` (independent of time zone). On February 28 in a non-leap year, entries from earlier February 29 dates are also shown with a note displaying their original date. On leap years, February 28 and February 29 match only their own dates. Can be toggled off in **Settings > Journal**.
- **Insights:** Available from the timeline summary card or **Settings > Journal > Insights**. Displays current and longest writing streaks (optional toggle in Settings), entry counts for this week, this month, and all time, total word count (computed in keyset-paged batches without loading the whole journal into memory), and plain Compose `Canvas` charts for mood over time (7 days, 30 days, and 12 months with null gaps), mood breakdown, and entries by weekday, plus top tags that open Search filtered to that tag.
- **Writing prompts and templates:** Includes 42 short, warm, secular built-in prompts across 7 themes and 5 built-in templates. A deterministic **Prompt of the day** card appears on the timeline (toggleable in Settings) and changes every day without repeating across adjacent cycle boundaries. The editor includes **Prompt** (with shuffle) and **Template** pickers that insert without erasing existing text. Custom templates can be created, edited, deleted, and reordered in **Settings > Journal > Templates**.

## Export (Markdown and PDF)

Open **Settings > Backup and restore > Export** (or choose **Export entry** from any entry's overflow menu) to export a readable copy without adding any third-party libraries.

- **Scopes and formats:** Export a single entry, a custom date range, a single tag, or everything, as either a **Markdown ZIP** (one UTF-8 `.md` file per entry named by date and slug, YAML front matter with escaped strings, emoji and non-Latin scripts preserved, relative `media/` links for photos and voice notes, and an `index.md` overview) or a **PDF** (generated with Android's built-in `PdfDocument` and `StaticLayout`, with a cover page, page numbers, wrapped text, emoji and RTL support, downsampled photos, and voice-note labels such as `Voice note, 0:42`).
- **Unencrypted warning and re-authentication:** Exported files are not encrypted. Every export shows the plain warning (`This file is not protected. Anyone who gets it can read it. For safekeeping, use an encrypted backup.`) with a **Back up now** shortcut, and requires fresh verification with your main PIN (subject to `LockoutPolicy`) or biometrics if enabled and available.
- **Vault gating and streaming safety:** Private vault entries are never included unless the vault is currently unlocked and you explicitly tick the unchecked-by-default option. Exports check available free space, stream directly to the chosen Storage Access Framework URI in pages, overwrite and delete any temporary files, and delete the partial document on cancellation or error.

## Private vault

Available in **Settings > Security > Private vault**, the private vault hides sensitive entries behind a separate 6-digit PIN.

- **Separate PIN and lockout:** The vault PIN must differ from your main PIN (and changing your main PIN to match the vault PIN is blocked). It is stored in its own Keystore-backed encrypted file with an independent `LockoutPolicy` counter. Biometrics are intentionally never accepted for the vault.
- **SQL-level isolation and honesty note:** Moving an entry into the vault clears any pin slot and hides it from the timeline, pinned strip, calendar, search and FTS, tag lists and counts, insights, streaks, On this day, reminders, backup reminder counts, storage totals, and public draft recovery. Note that vault entries live inside the same SQLCipher-encrypted database behind a `hidden` flag; the vault protects privacy against casual access while the app is unlocked, not against someone who already has full access to your unlocked database key.
- **Auto-lock and forgotten vault PIN:** The vault locks automatically when the app goes to the background, when the main journal locks, or after 2 minutes without interaction. It cannot be reset with your main PIN. If you forget the vault PIN, your only options are restoring from an encrypted backup (where hidden entries remain hidden until you pick a new vault PIN) or typing `DELETE` and entering your main PIN (lockout-enforced) to remove the vault PIN and permanently delete all private entries, vault drafts, FTS rows, and private attachments.

## Quick capture

- **Home screen widget:** A resizable 2x1 `RemoteViews` widget (`QuickCaptureWidgetProvider`) that adapts to light, dark, and Android 12+ dynamic colors. It shows only the VELORA mark and `New entry` and never queries the database or displays entry content, counts, or dates.
- **Launcher shortcut:** A static `New entry` shortcut on the app icon opens the new-entry screen after passing the lock gate.

## Hardening, R8, About, and Licenses

- **Release shrinking:** Release builds enable R8 code shrinking (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) using scoped keep rules in `app/proguard-rules.pro` covering stack-trace line numbers (with source filenames renamed), Room entities and generated `*_Impl` classes, SQLCipher JNI bindings, `kotlinx.serialization` serializers, and manifest entry points.
- **Runtime privacy and hardening:** `FLAG_SECURE` is mirrored onto every dialog, date picker, bottom sheet, and dropdown menu whenever screenshots are blocked, recents snapshots are disabled on Android 13+, autofill is excluded on the decor view, `IME_FLAG_NO_PERSONALIZED_LEARNING` and `IME_FLAG_NO_EXTRACT_UI` are applied to text inputs, the clipboard toolbar is suppressed on backup passphrase fields, sensitive PIN checks enforce `LockoutPolicy`, incoming intent destinations are validated against an allowlist, and debug builds enable `StrictMode` with `penaltyLog()`.
- **About and Open source licenses:** Reachable from **Settings > About**. Displays the app name, version, offline statement, declared permissions with plain reasons, permissions VELORA intentionally does not request, and a full **Open source licenses** screen covering every runtime dependency, the Kotlin standard library, bundled fonts (`Inter`, `Lora`, `Space Grotesk`), and the full SQLCipher BSD 3-Clause and OpenSSL notices (verified by unit tests against `app/build.gradle.kts` and `gradle/libs.versions.toml`).
- **Pre-release verification:** See `RELEASE_CHECKLIST.md` for the physical-device verification checklist before shipping a release build.

## Publishing

- **Launcher and store title:** The Android launcher label (`app_name`) is set to `Velora` (title case) to match Google Play metadata guidelines against ALL CAPS app titles, while the stylized in-app wordmark displays `VELORA`.
- **Package name and upgrades:** Keep `applicationId` and the Kotlin namespace as `com.ayomidade.journal.android` so updates continue installing over existing devices without stranding user data.
- **Adaptive icons:** Because `minSdk` is 26, only the adaptive launcher icons in `app/src/main/res/mipmap-anydpi/` are shipped.
- **AI Studio metadata:** The root `metadata.json` file is ignored by Android builds and is kept for AI Studio workspace compatibility. If you export this project to a standalone repository outside AI Studio, you can delete `metadata.json`.

## Release signing and CI

GitHub Actions (`.github/workflows/android.yml`) runs automatically on every push and pull request using JDK 17, with all actions pinned to major versions (`@v4`). It caches Gradle and Robolectric SDK jars, runs `:app:lintDebug` (failing on lint errors), `:app:testDebugUnitTest`, and `:app:assembleDebug`, and uploads both the debug APK (`debug-apk`) and the HTML unit test report (even on failure). Weekly dependency updates for Gradle and GitHub Actions are configured in `.github/dependabot.yml`.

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
