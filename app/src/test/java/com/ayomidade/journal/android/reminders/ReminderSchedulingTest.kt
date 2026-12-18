package com.ayomidade.journal.android.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.data.local.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class ReminderSchedulingTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var app: Application
    private lateinit var alarmManager: AlarmManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var scheduler: ReminderScheduler
    private val scopes = mutableListOf<CoroutineScope>()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        alarmManager = app.getSystemService(AlarmManager::class.java)
        notificationManager = app.getSystemService(NotificationManager::class.java)
        scheduler = ReminderScheduler(app)
        scheduler.cancelWritingReminder()
        scheduler.cancelBackupReminder()
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        scheduler.cancelWritingReminder()
        scheduler.cancelBackupReminder()
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private fun newSettingsRepository(): SettingsRepository {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also(scopes::add)
        val file = File(tempFolder.root, "reminder_settings_${UUID.randomUUID()}.preferences_pb")
        return SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @Test
    fun nextWritingReminder_handlesTimeZoneAndDstTransitions() {
        val ny = ZoneId.of("America/New_York")
        val allDays = setOf(1, 2, 3, 4, 5, 6, 7)

        // Empty days yields null.
        val thursdayMorning = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(9, 0), ny)
        assertNull(ReminderScheduleCalculator.nextWritingReminder(thursdayMorning, 20, 0, emptySet()))

        // Future time today.
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(20, 0), ny),
            ReminderScheduleCalculator.nextWritingReminder(thursdayMorning, 20, 0, allDays),
        )

        // Past or exact time today rolls to tomorrow.
        val thursdayEvening = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(20, 0), ny)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 12, 18), LocalTime.of(20, 0), ny),
            ReminderScheduleCalculator.nextWritingReminder(thursdayEvening, 20, 0, allDays),
        )

        // Selected weekdays skip inactive days (Thursday -> Saturday).
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 12, 19), LocalTime.of(8, 30), ny),
            ReminderScheduleCalculator.nextWritingReminder(thursdayEvening, 8, 30, setOf(1, 6)),
        )

        // DST spring-forward gap: 2026-03-08 02:30 does not exist in America/New_York -> 03:30 EDT.
        val beforeSpringGap = ZonedDateTime.of(LocalDate.of(2026, 3, 8), LocalTime.of(1, 30), ny)
        val springNext = ReminderScheduleCalculator.nextWritingReminder(beforeSpringGap, 2, 30, allDays)!!
        assertTrue(springNext.isAfter(beforeSpringGap))
        assertEquals(LocalDate.of(2026, 3, 8), springNext.toLocalDate())
        assertEquals(LocalTime.of(3, 30), springNext.toLocalTime())
        assertEquals(-4 * 3600, springNext.offset.totalSeconds)

        // DST fall-back overlap: 2026-11-01 01:30 occurs twice.
        val beforeOverlap = ZonedDateTime.of(LocalDate.of(2026, 11, 1), LocalTime.of(1, 0), ny)
        val fallNext = ReminderScheduleCalculator.nextWritingReminder(beforeOverlap, 1, 30, allDays)!!
        assertTrue(fallNext.isAfter(beforeOverlap))
        assertEquals(LocalDate.of(2026, 11, 1), fallNext.toLocalDate())
        assertEquals(LocalTime.of(1, 30), fallNext.toLocalTime())

        // During the later overlap offset, strictly after now advances to the next day (no duplicate fire).
        val laterOverlap = ZonedDateTime.of(LocalDate.of(2026, 11, 1), LocalTime.of(1, 30), ny)
            .withLaterOffsetAtOverlap()
        val afterFall = ReminderScheduleCalculator.nextWritingReminder(laterOverlap, 1, 30, allDays)!!
        assertTrue(afterFall.isAfter(laterOverlap))
        assertEquals(LocalDate.of(2026, 11, 2), afterFall.toLocalDate())
    }

    @Test
    fun rescheduleReceiver_schedulesEnabledAndCancelsDisabledAlarms() = runBlocking {
        val settings = newSettingsRepository()
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(8, 0), ZoneId.of("UTC"))

        settings.setWritingReminderEnabled(true)
        settings.setWritingReminderTime(21, 15)
        settings.setWritingReminderDays(setOf(1, 2, 3, 4, 5, 6, 7))
        settings.setBackupReminderEnabled(true)

        val nextWriting = ReminderRescheduleReceiver.handleReschedule(settings, scheduler, now)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(21, 15), ZoneId.of("UTC")),
            nextWriting,
        )
        val shadowAlarm = Shadows.shadowOf(alarmManager)
        assertEquals(2, shadowAlarm.scheduledAlarms.size)

        settings.setWritingReminderEnabled(false)
        settings.setBackupReminderEnabled(false)

        val afterDisable = ReminderRescheduleReceiver.handleReschedule(settings, scheduler, now)
        assertNull(afterDisable)
        assertTrue(shadowAlarm.scheduledAlarms.isEmpty())
    }

    @Test
    fun writingAlarm_skipsWhenWrittenTodayAndPostsGenericSecretNotificationOtherwise() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val settings = newSettingsRepository()
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(20, 0), zone)
        settings.setWritingReminderEnabled(true)
        settings.setWritingReminderTime(20, 0)
        settings.setWritingReminderDays(setOf(1, 2, 3, 4, 5, 6, 7))
        settings.updateReminderSnapshot(writtenTodayDateIso = "2026-12-17", cachedEntryCount = 5)

        val postedWhenWritten = ReminderAlarmReceiver.handleWritingAlarm(app, settings, scheduler, now)
        assertFalse(postedWhenWritten)
        assertTrue(Shadows.shadowOf(notificationManager).allNotifications.isEmpty())

        val expectedTomorrow = ZonedDateTime.of(LocalDate.of(2026, 12, 18), LocalTime.of(20, 0), zone)
        val scheduled = Shadows.shadowOf(alarmManager).scheduledAlarms
        assertEquals(1, scheduled.size)
        assertEquals(expectedTomorrow.toInstant().toEpochMilli(), scheduled.first().triggerAtMs)

        // When the user has not written today, post generic VISIBILITY_SECRET notification.
        settings.updateReminderSnapshot(writtenTodayDateIso = null, cachedEntryCount = 5)
        val postedWhenNotWritten = ReminderAlarmReceiver.handleWritingAlarm(app, settings, scheduler, now)
        assertTrue(postedWhenNotWritten)

        val notifications = Shadows.shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        val notification = notifications.first()
        assertEquals(Notification.VISIBILITY_SECRET, notification.visibility)
        assertEquals("Velora", notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals(
            "Take a minute to write.",
            notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
        assertNotNull(notification.contentIntent)
        val launchIntent = Shadows.shadowOf(notification.contentIntent).savedIntent
        assertEquals(
            ReminderContract.DESTINATION_NEW_ENTRY,
            launchIntent.getStringExtra(ReminderContract.EXTRA_DESTINATION),
        )
    }

    @Test
    fun backupAlarm_respectsDuePolicyAndPostsAtMostOncePerDay() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val settings = newSettingsRepository()
        val now = ZonedDateTime.of(LocalDate.of(2026, 12, 17), LocalTime.of(10, 0), ZoneId.of("UTC"))
        settings.setBackupReminderEnabled(true)

        // Below minimum entry threshold (3).
        settings.updateReminderSnapshot(writtenTodayDateIso = null, cachedEntryCount = 2)
        assertFalse(ReminderAlarmReceiver.handleBackupAlarm(app, settings, scheduler, now))
        assertTrue(Shadows.shadowOf(notificationManager).allNotifications.isEmpty())

        // At threshold and never backed up -> due once today.
        settings.updateReminderSnapshot(writtenTodayDateIso = null, cachedEntryCount = 3)
        assertTrue(ReminderAlarmReceiver.handleBackupAlarm(app, settings, scheduler, now))
        val notifications = Shadows.shadowOf(notificationManager).allNotifications
        assertEquals(1, notifications.size)
        assertEquals(Notification.VISIBILITY_SECRET, notifications.first().visibility)
        assertEquals("2026-12-17", settings.settings.first().lastBackupNotificationDateIso)
        val launchIntent = Shadows.shadowOf(notifications.first().contentIntent).savedIntent
        assertEquals(
            ReminderContract.DESTINATION_SETTINGS,
            launchIntent.getStringExtra(ReminderContract.EXTRA_DESTINATION),
        )

        // Calling again the same day does not post a duplicate notification.
        assertFalse(ReminderAlarmReceiver.handleBackupAlarm(app, settings, scheduler, now.plusHours(2)))
        assertEquals(1, Shadows.shadowOf(notificationManager).allNotifications.size)

        // Recording a backup clears lastBackupNotificationDateIso.
        settings.recordBackup(now.plusHours(3).toInstant().toEpochMilli(), 3)
        assertNull(settings.settings.first().lastBackupNotificationDateIso)
    }
}
