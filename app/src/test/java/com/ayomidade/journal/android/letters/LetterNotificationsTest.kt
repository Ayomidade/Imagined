package com.ayomidade.journal.android.letters

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.ayomidade.journal.android.R
import com.ayomidade.journal.android.data.local.SettingsRepository
import com.ayomidade.journal.android.reminders.ReminderAlarmReceiver
import com.ayomidade.journal.android.reminders.ReminderContract
import com.ayomidade.journal.android.reminders.ReminderNotifications
import com.ayomidade.journal.android.reminders.ReminderScheduleCalculator
import com.ayomidade.journal.android.reminders.ReminderScheduler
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
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 36])
class LetterNotificationsTest {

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
        scheduler.cancelLetterAlarm()
        notificationManager.cancelAll()
    }

    @After
    fun tearDown() {
        scheduler.cancelLetterAlarm()
        notificationManager.cancelAll()
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private fun newSettingsRepo(): SettingsRepository {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        scopes.add(scope)
        val file = File(tempFolder.root, "letter_prefs_${UUID.randomUUID()}.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        return SettingsRepository(dataStore)
    }

    @Test
    fun singleAlarmCoversSixtyLetters_andPicksEarliestDate() {
        val zone = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 12, 18, 8, 0, 0, 0, zone)
        val openDates = (1..60).map { offset ->
            now.toLocalDate().plusDays(offset.toLong()).toString()
        }.toSortedSet()

        val scheduled = scheduler.scheduleLetterAlarm(
            openDatesIso = openDates,
            lastNotifiedDateIso = null,
            hour = 9,
            minute = 30,
            now = now,
        )
        val expected = ZonedDateTime.of(2026, 12, 19, 9, 30, 0, 0, zone)
        assertEquals(expected, scheduled)

        val shadowAlarm = Shadows.shadowOf(alarmManager)
        val matching = shadowAlarm.scheduledAlarms.filter {
            Shadows.shadowOf(it.operation).savedIntent.action == ReminderContract.ACTION_LETTER_READY
        }
        assertEquals(1, matching.size)
        assertEquals(expected.toInstant().toEpochMilli(), matching.first().triggerAtMs)
    }

    @Test
    fun nextLetterAlarm_handlesSameDayAlreadyNotified_andRescheduleAll() {
        val zone = ZoneId.of("Europe/London")
        val now = ZonedDateTime.of(2026, 12, 18, 10, 0, 0, 0, zone)
        val dates = setOf("2026-12-18", "2026-12-25")

        val nextAfterNotified = ReminderScheduleCalculator.nextLetterAlarm(
            now = now,
            openDatesIso = dates,
            lastNotifiedDateIso = "2026-12-18",
            hour = 9,
            minute = 0,
        )
        assertEquals(ZonedDateTime.of(2026, 12, 25, 9, 0, 0, 0, zone), nextAfterNotified)

        val emptyNext = ReminderScheduleCalculator.nextLetterAlarm(
            now = now,
            openDatesIso = emptySet(),
            lastNotifiedDateIso = null,
        )
        assertNull(emptyNext)
    }

    @Test
    fun letterNotification_isGenericAndSecretVisibility_noLabelDateOrCount() {
        ReminderNotifications.ensureChannels(app)
        val channel = notificationManager.getNotificationChannel(ReminderContract.CHANNEL_LETTERS)
        assertNotNull(channel)
        assertEquals(Notification.VISIBILITY_SECRET, channel.lockscreenVisibility)

        val notif = ReminderNotifications.buildLetterReadyNotification(app)
        assertEquals(Notification.VISIBILITY_SECRET, notif.visibility)
        assertEquals(
            app.getString(R.string.letter_notification_body),
            notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
        )
        assertEquals(
            "VELORA",
            notif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
        val text = notif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse(text.any { it.isDigit() })
        assertEquals(
            ReminderContract.DESTINATION_LETTERS,
            Shadows.shadowOf(notif.contentIntent).savedIntent.getStringExtra(ReminderContract.EXTRA_DESTINATION),
        )
    }

    @Test
    fun handleLetterAlarm_postsOncePerDayAndReschedulesNextDate() = runBlocking {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val settingsRepo = newSettingsRepo()
        settingsRepo.setLetterNotificationTime(9, 0)
        settingsRepo.updateCachedLetterOpenDates(setOf("2026-12-18", "2026-12-22"))

        val zone = ZoneId.of("UTC")
        val morning = ZonedDateTime.of(2026, 12, 18, 9, 0, 0, 0, zone)

        val firstPosted = ReminderAlarmReceiver.handleLetterAlarm(app, settingsRepo, scheduler, morning)
        assertTrue(firstPosted)
        assertEquals("2026-12-18", settingsRepo.settings.first().lastLetterNotificationDateIso)

        val secondPostedSameDay = ReminderAlarmReceiver.handleLetterAlarm(app, settingsRepo, scheduler, morning.plusMinutes(5))
        assertFalse(secondPostedSameDay)

        val shadowAlarm = Shadows.shadowOf(alarmManager)
        val nextAlarm = shadowAlarm.scheduledAlarms.last {
            Shadows.shadowOf(it.operation).savedIntent.action == ReminderContract.ACTION_LETTER_READY
        }
        assertEquals(
            ZonedDateTime.of(2026, 12, 22, 9, 0, 0, 0, zone).toInstant().toEpochMilli(),
            nextAlarm.triggerAtMs,
        )
    }

    @Test
    fun handleLetterAlarm_cancelsWhenNoPendingDates() = runBlocking {
        val settingsRepo = newSettingsRepo()
        scheduler.scheduleLetterAlarm(setOf("2026-12-25"), null, 9, 0)
        val posted = ReminderAlarmReceiver.handleLetterAlarm(app, settingsRepo, scheduler, ZonedDateTime.now())
        assertFalse(posted)
        val matching = Shadows.shadowOf(alarmManager).scheduledAlarms.filter {
            Shadows.shadowOf(it.operation).savedIntent.action == ReminderContract.ACTION_LETTER_READY
        }
        assertTrue(matching.isEmpty())
    }
}
