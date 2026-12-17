# Ayomidade

Ayomidade is a private, single-user, offline personal journal for Android written in Kotlin and Jetpack Compose (Material 3). It has no backend, no account system, and no internet permission. All entries are stored locally in a SQLCipher-encrypted Room database, and the app is protected by a 6-digit PIN and optional biometric unlock.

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

Because Ayomidade has no account system, no backend, and Android Auto Backup disabled, your journal lives only on your phone unless you back it up. Open **Settings > Backup and restore** to create a single `.journalbackup` file that you can save anywhere (such as cloud storage, a USB drive, or another app via Share).

- **Portable and encrypted:** Each backup starts with a small plain header containing only format and key-derivation parameters (nothing about your entries). Everything after the header is a ZIP archive (containing `manifest.json`, `data.json`, and an `attachments/` folder reserved for future media) encrypted in 1 MB chunks with AES-256-GCM. Every chunk is authenticated so tampering, reordering, or truncation is rejected.
- **No recovery for forgotten passphrases:** The encryption key is derived solely from the passphrase you choose (using `PBKDF2WithHmacSHA256` with 600,000 iterations and a random 16-byte salt). Ayomidade never stores your backup passphrase, never ties backups to the Android Keystore, and never sends anything to a server. If you forget the passphrase, the backup file cannot be opened by anyone. There is no recovery.
- **Never exported:** PIN hashes, salts, lockout state, Keystore keys, the database encryption key, and security settings (biometric and screenshot preferences) are excluded from backups.
- **Restoring safely:** Before applying a restore, Ayomidade verifies the file and shows a preview (entry count, tag count, and date range). You can choose **Merge** (matches by UUID, adds missing entries, keeps the newer `updatedAt`, never deletes) or **Replace everything** (requires typing `REPLACE` and automatically saves an encrypted safety copy on this device so you can undo the replace once).

## Release signing and CI

GitHub Actions (`.github/workflows/android.yml`) runs automatically on every push and pull request using JDK 17. It caches Gradle and Robolectric SDK jars, runs `:app:lintDebug`, `:app:testDebugUnitTest`, and `:app:assembleDebug`, and uploads the debug APK as the `debug-apk` artifact.

> **Important warning:** You must use the exact same release keystore for every release of Ayomidade and back it up safely (for example in a password manager and an encrypted offline backup). Because Android ties app upgrades and private app storage to the signing certificate, losing this keystore or signing a future build with a different key prevents installing updates and forces an uninstall, which permanently erases all journal entries stored on the device. Never commit a keystore or its passwords to Git.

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
