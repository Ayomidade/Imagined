# VELORA Release Checklist

Run these manual checks on a physical Android phone before publishing or installing a signed release APK on a daily-driver device.

## 1. Build, signing, and installation

- [ ] Confirm all three release APKs (`universal`, `armeabi-v7a`, `arm64-v8a`) were signed with the exact same permanent upload keystore (`apksigner verify --print-certs *.apk`) and have distinct `versionCode` values (`base * 10 + 0/1/2`).
- [ ] Confirm release `applicationId` is `com.ayomidade.journal.android`, `versionCode` incremented, and `versionName` matches the release tag.
- [ ] Fresh install: onboarding completes, 6-digit PIN setup succeeds, optional post-setup restore prompt appears, and app starts locked after force-stop and relaunch.
- [ ] Upgrade install over the previous Phase 9 release: Room migrates cleanly from schema v8 to v9 (rebuilding the diacritic-folded `entries_fts` index and merging any tags that differ only by diacritics) with all existing entries (visible and hidden), letters, tags, pins, templates, drafts, attachments, and `backup_destinations` intact.
- [ ] Side-by-side install: install `app-debug.apk` alongside `app-release.apk`. Confirm two launcher icons (`Velora Debug` and `Velora`), independent PINs/data, working camera capture (`FileProvider`), notifications, widget, and app shortcut on both.
- [ ] Confirm in Android Settings > Apps > Velora > Permissions that no network/internet, storage, or camera permission is listed or requested.

## 2. Encrypted backup and restore (format v5)

- [ ] Create a `.journalbackup` file with entries, pinned items, hidden vault entries, sealed and opened letters, photos, voice notes, templates, and custom settings.
- [ ] Confirm the backup reminder entry count in Settings reflects visible non-letter and opened-letter entries only.
- [ ] Restore the backup on a fresh install or secondary build via **Replace everything** (verify typing `REPLACE` is required) and confirm undo restores the prior state.
- [ ] Restore via **Merge** and confirm newer `updatedAt` wins, combined pins stay visible, nothing is deleted, and an already-opened letter beats a sealed copy even with an older `updatedAt`.
- [ ] Confirm restored hidden entries stay hidden until a new vault PIN is configured.
- [ ] Confirm an older v1, v2, v3, or v4 backup still restores cleanly.

## 2b. Backup destinations, cloud apps, automatic backups, and Privacy proof

- [ ] **Local folder / SD card:** Open **Settings > Backup and restore > Backup health > Add folder**, pick a folder on internal storage (and an SD card if available), set keep count to `2`, place an unrelated file (`notes.txt`) and a fake `.journalbackup` file inside, run 3 backups, and confirm the newest 2 valid backups remain while `notes.txt` and the fake file are untouched.
- [ ] **Google Drive (create and overwrite):** Tap **Link cloud file**, create a `.journalbackup` file inside Google Drive, run a backup, confirm status (`Verified` or `Saved but not verified`) and the exact message `"Handed to your cloud app. It uploads when your phone is online."`, then run a second backup and confirm it overwrites cleanly without duplicating the file or losing the prior copy on failure.
- [ ] **Second cloud app:** Repeat **Link cloud file**, backup, and overwrite against another installed cloud provider (such as OneDrive, Dropbox, or MEGA) if available. Verify whether that provider supports read-back verification and confirm any provider that rejects overwrite transitions cleanly to **Needs attention** with a **Pick again** prompt.
- [ ] **Share once:** Run a one-off backup share via the system share sheet to another app; return to VELORA and confirm the temporary file is removed from cache.
- [ ] **Airplane mode:** Turn on airplane mode and run backups to both the local folder and the linked cloud file; verify no crash or network error occurs and that the local folder succeeds while the cloud file queues or surfaces honest status.
- [ ] **Restore and Test a backup from each provider:** Pick a backup from the local folder, Google Drive, and any second cloud app using **Test a backup** (confirm exact counts and that no database entries, settings, or media change) and then restore from one via **Settings > Restore from backup**. Confirm `backup_destinations` stays intact after a Replace restore.
- [ ] **Cancellation and permission revocation:** Cancel a backup mid-run (especially with large media) and confirm no partial file remains in the destination folder. Revoke persisted access or delete/move the linked cloud file in the cloud app, run a backup, confirm **Needs attention**, then tap **Pick again** to relink.
- [ ] **Automatic backups:** Open **Settings > Backup and restore > Automatic backups**. Test **After N new entries** (for example `2`) and **Only while charging**; verify reminder-only mode runs without a saved passphrase, then enable **Remember my backup passphrase on this phone**, confirm unattended backup runs (and that the notification is `VISIBILITY_SECRET` with generic wording and no counts or file names), and verify **Remove** clears the saved passphrase.
- [ ] **Health status and Home card:** Confirm overall status moves between **Not protected**, **Partly protected** (folder only or cloud only), and **Protected** (both enabled folder and cloud within 7 days, showing `"Your journal is safe in more than one place."`), and confirm the Home timeline reminder card reflects attention-needed and health status.
- [ ] **Privacy proof screen:** Open **Settings > Privacy and lock > Privacy**. Confirm live checks show no `INTERNET`, no `ACCESS_NETWORK_STATE`, Auto Backup off, screenshots blocked (and flips when toggled), database encrypted, plain-language reasons for every listed permission, accurate version/code, and a SHA-256 signing certificate fingerprint matching `apksigner verify --print-certs`.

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

## 7. Letters to future you

- [ ] Compose a letter with a unique word in the title/body, a short label, and a photo or voice note; seal it for tomorrow and verify the honest non-cryptographic-lock note appears on the Review step and the `POST_NOTIFICATIONS` rationale appears on first seal.
- [ ] Verify the **Letters to future you** screen shows only the label, sealed date, and countdown, and confirm searching for the unique word, browsing calendar, tags, insights, streaks, On this day, and storage totals show nothing from the sealed letter.
- [ ] Verify Markdown and PDF bulk export skip the sealed letter and display the skipped-letter count.
- [ ] Test **Postpone** (confirm earlier dates cannot be selected), cancel **Open early** before the 10-second countdown completes, and verify rolling the phone clock backwards does not re-seal a letter once ready or opened.
- [ ] Advance the phone date to tomorrow (or the scheduled date) and verify the generic notification (`"A letter is waiting for you."`) arrives at the configured time with `VISIBILITY_SECRET` and no label, date, or count.
- [ ] Open the ready letter, record an optional current mood (`moodNow`), confirm the calm reveal with elapsed time and media, test **Write a reply to your past self**, and verify the opened letter now appears in the timeline with the subtle envelope icon and in search, calendar, tags, and insights.
- [ ] Verify **Delete** on a sealed letter requires typing `DELETE` and permanently deletes the letter and its media.

## 8. Patterns and Your week

- [ ] With fewer than 20 rated entries or fewer than 14 days, open **Insights > Patterns** and confirm the friendly progress empty state appears.
- [ ] With 20+ rated entries across 14+ days, verify the **Patterns** timeline card appears and **Insights > Patterns** renders all qualifying cards with plain Compose charts, shape/text cues (not color alone), entry counts, and **Early signal** / **Steady pattern** labels.
- [ ] Tap **How is this worked out?** on a card and confirm the bottom sheet shows the calculation explanation, time-zone note (for Time of day), and non-medical disclaimer, and respects `FLAG_SECURE` when screenshots are blocked.
- [ ] Hide a pattern type, confirm it leaves both the tab and the timeline card when all are hidden, then restore it from **Hidden patterns**. Toggle **Patterns** off and on in **Settings > Journal**.
- [ ] Verify hidden vault entries, sealed letters, drafts, and unrated entries never affect any pattern calculation or Your week card.
- [ ] Verify **Your week** card appears from Sunday 18:00 through Monday, opens the 12-week review screen, handles partial and empty weeks kindly, respects Monday/Sunday week start, and offers **Write a reflection**.
- [ ] Enable the optional Sunday evening **Your week** alert in **Settings > Journal > Reminders** (off by default) and confirm the notification uses `VISIBILITY_SECRET` and reads strictly `"Your week is ready."` with no numbers or moods.
- [ ] Confirm Patterns and Your week remain readable at 200% font scale, in landscape, in light and dark themes, and with TalkBack enabled.

## 9. Languages, local prompts, and diacritic search

- [ ] Open **Settings > Appearance > Language** and switch through **Follow my phone**, **English**, **Nigerian Pidgin**, **Yorùbá**, **Igbo**, and **Hausa** (including on a phone whose system language settings do not list Nigerian Pidgin). Confirm the **Beta** badge appears on unreviewed languages.
- [ ] Confirm switching languages keeps the app unlocked and preserves unsaved settings/state without crashing or locking back to the PIN gate.
- [ ] Walk through Timeline, Calendar, Search, Editor, Insights/Patterns, Letters, Settings, and Privacy proof in each language. Confirm untranslated strings fall back cleanly to English with no raw format tokens (`%s`, `%1$d`) or missing-resource crashes.
- [ ] Inspect Yorùbá, Igbo, and Hausa text on-device (`ṣ`, `ẹ`, `ọ`, `ụ`, `ɓ`, `ɗ`, `ƙ`, tone marks) to verify glyphs render cleanly with no missing-box placeholders or mixed baselines.
- [ ] Confirm dates, times, and numbers format cleanly in Nigerian Pidgin (`pcm`) without ICU crashes or blank labels.
- [ ] Confirm **Prompt of the day**, the editor's **Prompt** and **Template** pickers, and the **Your week** reflection prompt switch to the active language's local pack (and include the **Everyday life** theme in English).
- [ ] Create entries containing `ṣe`, `ọdọ`, `ụlọ`, and `ɓaba`; verify searching `se`, `odo`, `ulo`, and `baba` finds them and highlights the matching word without stripping diacritics from the saved entry text.
- [ ] Test tag creation, rename, and merge with diacritic variants (for example renaming `odo` to `ọdọ`); confirm the merge prompt appears and entries stay tagged without duplicates.

## 10. Low-RAM and small-screen phones

- [ ] Test on a real Android 8 or 9 phone with 2 GB RAM (or a 32-bit `armeabi-v7a` device): install the `armeabi-v7a` APK and confirm the SQLCipher-encrypted database opens cleanly on first launch and across restarts.
- [ ] Repeat installation on an `arm64-v8a` phone with both the `arm64-v8a` APK and the `universal` APK.
- [ ] Confirm **Lite mode** defaults to ON on the low-RAM phone and can be toggled off and back on in **Settings > Appearance > Lite mode** without crashes or missing images.
- [ ] Measure real-device performance on the entry-level phone:
  - [ ] Cold start time to the PIN gate (and check `VeloraApplication.lastStartupDurationMs` on a debug build).
  - [ ] PIN unlock latency stays at or under 1 second on a newly calibrated PIN.
  - [ ] Memory usage (PSS) while scrolling entries with multiple photo attachments stays stable in Lite mode.
  - [ ] Inspect `logcat` on the debug build for any unexpected `StrictMode` warnings.
- [ ] Test layouts on a `320dp` wide / `480x800` display in both portrait and landscape, and with 200% font scale: verify the PIN pad (`48dp` minimum keys), bottom navigation bar, Timeline cards, Editor toolbar, Settings language picker, and Lite mode switch have no clipped or overlapping text.

## 11. Year in pixels, Year in review, and shareable recap

- [ ] Open **Insights > Year** on a real phone: verify months render as scrollable rows on compact widths (including `320dp`), and check the 12 by 31 grid in landscape and tablet/expanded widths to confirm cells scale cleanly with legends and non-color glyph cues.
- [ ] Confirm leap year `29 February` appears when viewing a leap year, today is highlighted, tapping any day shows its date, average mood, entry count, and **Open day**, and private vault entries, sealed letters, and drafts are never counted.
- [ ] Confirm TalkBack announces each day clearly (date, entry count, average mood, and today marker), grouped by month, along with a readable year summary.
- [ ] Open **Year in review** (and verify the timeline card window between 20 December and 31 January), swipe through every slide including the mood trend shape, letters opened count, and backups made count, and confirm zero entry text, titles, tags, or attachments appear.
- [ ] Enable the optional Year in review notification (off by default) in **Settings > Journal > Reminders** and verify it fires at the configured time on 20 December with `VISIBILITY_SECRET` and strictly `"Your year is ready."`.
- [ ] Create both a story (`1080x1920`) and square (`1080x1080`) recap card on a real phone: verify the checklist defaults (grid, days written, longest streak, and `"Made with Velora"` ON; average mood numbers and entry counts OFF), confirm the live preview matches the exported PNG, and confirm the first-share notice appears before sharing.
- [ ] Share the generated PNG to another app (and also test **Save PNG** via the system document picker): inspect the received image and its metadata to confirm no entry text, titles, tags, EXIF, or unexpected metadata is present, and confirm the temporary PNG in `recap_share/` is removed after sharing, locking, and relaunching.
- [ ] Verify `FLAG_SECURE` blocks screenshots on the preview screen and first-share dialog when **Allow screenshots** is off, and check Lite mode / 2 GB RAM phones stay smooth during PNG export.

## 12. Voice notes up to 60 minutes

- [ ] **Record 3 minutes with screen off:** Start recording from the editor, lock the phone and turn the screen off for 3 minutes, confirm the ongoing notification shows **"VELORA is recording a voice note"** with **Pause** and **Stop** actions and no journal content, unlock VELORA, confirm the in-app banner returns you to the recorder, stop and save, and verify the full 3-minute note plays back with smooth seeking, **-15s** / **+15s** buttons, and speeds **0.75x** to **2x**.
- [ ] **Kill app mid-recording and recover it:** Record for at least 1 minute, force-stop/kill the app process from Recents or system settings, relaunch and unlock VELORA, verify **"Recover unfinished voice note"** appears, tap **Attach to draft**, and confirm the note plays back and temporary files under `cacheDir/audio_temp/sessions/` are deleted. Repeat once and tap **Discard** to verify cleanup.
- [ ] **Record past 55-minute warning:** Record continuously past **55:00** and confirm the warning displays **"5 minutes left"** while recording remains stable; verify auto-stop and save at **60:00** with **H:MM:SS** display everywhere.
- [ ] **Take a phone call during recording:** Start recording, receive or place a phone call (or trigger audio focus loss / unplug headphones), confirm recording pauses automatically without losing previously captured audio, and resume or save cleanly afterward.
- [ ] **Back up and restore a long note:** Create an encrypted backup containing a long voice note, verify **Settings > Storage** reports the voice note total accurately, restore on a clean install (and verify an older pre-Phase-12 backup still restores), and confirm byte-identical playback and seeking.

## 13. Personal picture and onboarding tour

- [ ] **Set a personal picture:** Open **Settings > Appearance > Your picture**, tap **Choose a photo**, confirm the zero-permission system Photo Picker opens, pan and pinch-zoom inside the circular crop screen, save, and verify no plaintext copy exists in app storage.
- [ ] **Check everywhere the emblem appears:** Confirm the saved picture appears in the home header, navigation rail (wide screens), PIN/lock screen, Settings About, About screen, and notifications (while respecting **Show my picture in notifications** and keeping the small status bar icon as a silhouette). Remove the photo and verify **VELORA default** returns everywhere.
- [ ] **Add home screen shortcut:** Tap **Add my picture to the home screen**, confirm the honest note about Android launcher icons is visible, confirm the pinned shortcut uses your circular picture labeled **VELORA**, opens `MainActivity`, and handles unsupported launchers gracefully.
- [ ] **Verify backup v6 and export exclusions:** Export an encrypted backup with a picture, confirm **Replace** restores it (and **Undo** restores the prior photo), confirm **Merge** keeps a local picture and fills in a missing one, confirm an older backup (`v1..v5`) still restores, and confirm the picture never appears in Markdown/PDF exports or recap share cards.
- [ ] **Run the onboarding tour on a fresh install:** Complete PIN setup and optional restore, confirm the 6-card tour appears once (never behind the lock screen), check page dots, **Skip**, **Back**, **Next**, **Open Backup health** (card 5), **Open Privacy proof** (card 6), and **Write my first entry**.
- [ ] **Replay tour and update card:** On an existing install updating, confirm **"New here? Take a 1 minute tour"** appears once on the timeline and dismisses cleanly; confirm **Settings > Help > Take the tour** replays it anytime.

## 14. Vector brand mark

- [ ] **Launcher icon masks:** Inspect the adaptive launcher icon in both circle and squircle masks and confirm the open ring, `V`, and amber spark sit centered inside the safe zone with no clipping.
- [ ] **Themed icon (Android 13+):** Enable themed icons in system settings and confirm the monochrome silhouette renders cleanly as a single color without halos or gradients.
- [ ] **Splash screen:** Cold-launch the app and confirm the transparent vector mark is centered on the midnight splash background with no portrait image or harsh border.
- [ ] **Status bar notification icon:** Trigger a writing or backup reminder and confirm the small status bar icon displays the white silhouette cleanly at 24dp.
- [ ] **Notification picture:** With **Show my picture in notifications** enabled and no custom photo set, confirm the circular notification large icon shows the full-bleed vector mark; toggle the switch off and confirm it is omitted.
- [ ] **In-app header logo and PIN screen:** Confirm the full-bleed vector mark appears cleanly in the home header, navigation rail (wide screens), splash overlay, PIN/lock screen, Settings About, and About screen with no excessive zoom or cropping.
- [ ] **Widget icon:** Place the quick capture widget on the home screen and confirm the tinted vector silhouette renders sharply in light and dark themes.
