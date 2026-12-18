# VELORA Release Checklist

Run these manual checks on a physical Android phone before publishing or installing a signed release APK on a daily-driver device.

## 1. Build, signing, and installation

- [ ] Confirm the release APK was signed with the permanent upload keystore (`apksigner verify --print-certs app-release.apk`).
- [ ] Confirm release `applicationId` is `com.ayomidade.journal.android`, `versionCode` incremented, and `versionName` matches the release tag.
- [ ] Fresh install: onboarding completes, 6-digit PIN setup succeeds, optional post-setup restore prompt appears, and app starts locked after force-stop and relaunch.
- [ ] Upgrade install over the previous Phase 5 release: Room migrates cleanly from schema v5 to v6 with all existing entries, tags, pins, templates, drafts, and attachments intact and visible (`hidden = 0`).
- [ ] Side-by-side install: install `app-debug.apk` alongside `app-release.apk`. Confirm two launcher icons (`Velora Debug` and `Velora`), independent PINs/data, working camera capture (`FileProvider`), notifications, widget, and app shortcut on both.
- [ ] Confirm in Android Settings > Apps > Velora > Permissions that no network/internet, storage, or camera permission is listed or requested.

## 2. Encrypted backup and restore (format v4)

- [ ] Create a `.journalbackup` file with entries, pinned items, hidden vault entries, photos, voice notes, templates, and custom settings.
- [ ] Confirm the backup reminder entry count in Settings reflects visible entries only.
- [ ] Restore the backup on a fresh install or secondary build via **Replace everything** (verify typing `REPLACE` is required) and confirm undo restores the prior state.
- [ ] Restore via **Merge** and confirm newer `updatedAt` wins, combined pins stay visible, and nothing is deleted.
- [ ] Confirm restored hidden entries stay hidden until a new vault PIN is configured.
- [ ] Confirm an older v1, v2, or v3 backup still restores cleanly.

## 3. Unencrypted export (Markdown and PDF)

- [ ] Open **Settings > Backup and restore > Export** and confirm the exact unencrypted warning and **Back up now** shortcut appear.
- [ ] Confirm fresh authentication (main PIN or enabled biometrics) is required before every export.
- [ ] Export a single entry (from its detail overflow menu), a date range, a tag, and all entries.
- [ ] Open a Markdown ZIP on another device/viewer: verify `index.md`, one `.md` file per entry with YAML front matter, emoji/non-Latin characters, and working relative `media/` links for photos and voice notes.
- [ ] Open a PDF export: verify cover page, pagination, long wrapped paragraphs, emoji/RTL text, clear downsampled photos, and `Voice note, M:SS` labels.
- [ ] Cancel an export mid-way and confirm no partial output file remains.
- [ ] Confirm private vault entries are excluded while the vault is locked and excluded by default while unlocked, and included only when the user ticks the explicit option while unlocked.

## 4. Private vault

- [ ] Set a 6-digit vault PIN; verify the main PIN is rejected.
- [ ] Try changing the main PIN to match the vault PIN; verify it is blocked.
- [ ] Move a pinned entry into the vault; verify it disappears from the timeline, pinned strip, calendar, search, tag counts, insights, streaks, On this day, and storage totals.
- [ ] Verify 5 wrong vault PIN attempts trigger a 30-second vault lockout without locking out the main PIN, and verify no biometric option is offered for the vault.
- [ ] Leave the vault open for 2 minutes without touching the screen (and also background the app); confirm it auto-locks immediately and hides any open vault entry, editor, or photo viewer.
- [ ] Test **Move out** and verify the entry returns to the timeline unpinned.
- [ ] Test the forgotten vault PIN wipe flow (`DELETE` + main PIN) on a throwaway journal and confirm all private entries, drafts, and attachments are permanently removed.

## 5. Quick capture widget and shortcut

- [ ] Add the 2x1 Velora widget to the home screen; verify it shows only the app mark and `New entry` (no counts, dates, or snippets) in light mode, dark mode, and Material You dynamic colors.
- [ ] Tap the widget while the app is locked; verify the lock gate appears first, then the new-entry editor opens automatically after unlock.
- [ ] Long-press the launcher icon and tap `New entry`; verify the same behavior.

## 6. Privacy, R8, accessibility, and polish

- [ ] With **Allow screenshots** off (default): attempt a screenshot on the timeline, editor, dialogs, date picker, bottom sheets, dropdown menus, and vault; verify all are blocked. Check the Recents switcher and confirm the preview is hidden (Android 13+).
- [ ] Confirm backup passphrase fields do not show copy/paste selection menus and soft keyboards do not offer personalized word suggestions from journal entries.
- [ ] Exercise R8-minified release build end to end: Room queries, FTS search, SQLCipher reopen, Navigation Compose routes, backup serialization, reminder alarm receipt, and widget update (no `ClassNotFoundException` or `SerializationException`).
- [ ] Test with TalkBack enabled and with system font scale set to 200% and largest display size; verify no clipped buttons, all touch targets are at least 48dp, and every icon button has a clear spoken label.
- [ ] Test with **Remove animations** enabled (reduced motion) and on a tablet/foldable or landscape split-screen layout.
- [ ] Open **Settings > About** and **Open source licenses**; verify version, permissions list, and SQLCipher/OpenSSL notice render cleanly.
