package com.clodhub.reminders

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.time.Instant

// Local notifications before each confirmed booking, scheduled with AlarmManager and shown by BookingReminderReceiver.
// The reminders and their texts are kept in the application's private preferences, so the receiver can schedule them
// again after the device restarts or the application is updated. The application's manifest declares the receiver
// (implementation/android/src/main/AndroidManifest.xml) and, on Android 13 and later, asks for POST_NOTIFICATIONS.
class BookingReminders(
    private val context: Context,
    private val leadMinutes: List<Int>,
    channelName: String,
    smallIcon: Int = context.applicationInfo.icon,
    private val now: () -> Instant = Instant::now,
) {
    init {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_DEFAULT))
        preferences(context).edit().putInt(ICON, smallIcon).apply()
    }

    // Whether reminders can appear: notifications are allowed for the application and the channel is not muted.
    fun canNotify(): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    // Schedules the plan for these bookings, replacing every reminder scheduled before; returns the plan.
    fun replaceAll(bookings: List<ReminderBooking>, texts: (PlannedReminder) -> ReminderText): List<PlannedReminder> {
        val plan = reminderPlan(bookings, leadMinutes, now())
        val wanted = plan.map { it.id }.toSet()
        val alarms = context.getSystemService(AlarmManager::class.java)
        for (old in stored(context)) if (old.id !in wanted) alarms.cancel(alarm(context, old.id))
        val scheduled = plan.map { reminder ->
            val text = texts(reminder)
            ScheduledReminder(reminder.id, reminder.bookingId, reminder.at, text.title, text.body)
        }
        scheduled.forEach { schedule(context, it) }
        store(context, scheduled)
        return plan
    }

    // Removes the booking's scheduled and shown reminders, as when it is cancelled.
    fun cancel(bookingId: String) {
        val (gone, kept) = stored(context).partition { it.bookingId == bookingId }
        val alarms = context.getSystemService(AlarmManager::class.java)
        gone.forEach { alarms.cancel(alarm(context, it.id)) }
        val manager = context.getSystemService(NotificationManager::class.java)
        (gone.map { it.id } + leadMinutes.map { reminderId(bookingId, it) }).distinct().forEach { manager.cancel(it, 0) }
        store(context, kept)
    }

    companion object {
        const val CHANNEL_ID = "booking-reminders"
        // The extra of the intent that opens the application from a reminder: the booking's id.
        const val EXTRA_BOOKING_ID = "com.clodhub.reminders.BOOKING_ID"
        internal const val ACTION_REMIND = "com.clodhub.reminders.REMIND"
        private const val PREFERENCES = "com.clodhub.reminders"
        private const val SCHEDULED = "scheduled"
        private const val ICON = "smallIcon"

        // Schedules the kept reminders that are still to come again, and forgets the rest; the receiver calls it after
        // a restart or an update, and an application may call it at start.
        fun restore(context: Context) {
            val due = ScheduledReminders.due(stored(context), Instant.now())
            due.forEach { schedule(context, it) }
            store(context, due)
        }

        internal fun show(context: Context, id: String) {
            val all = stored(context)
            val reminder = all.firstOrNull { it.id == id } ?: return
            store(context, all.filter { it.id != id })
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.putExtra(EXTRA_BOOKING_ID, reminder.bookingId)
            val builder = Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(preferences(context).getInt(ICON, context.applicationInfo.icon))
                .setContentTitle(reminder.title)
                .setContentText(reminder.body)
                .setStyle(Notification.BigTextStyle().bigText(reminder.body))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setAutoCancel(true)
            if (open != null) {
                builder.setContentIntent(PendingIntent.getActivity(context, id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            context.getSystemService(NotificationManager::class.java).notify(id, 0, builder.build())
        }

        private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

        private fun stored(context: Context) = ScheduledReminders.decode(preferences(context).getString(SCHEDULED, null))

        private fun store(context: Context, reminders: List<ScheduledReminder>) {
            preferences(context).edit().putString(SCHEDULED, ScheduledReminders.encode(reminders)).apply()
        }

        // One alarm per reminder, told apart by its data address.
        private fun alarm(context: Context, id: String): PendingIntent {
            val intent = Intent(context, BookingReminderReceiver::class.java).setAction(ACTION_REMIND).setData(Uri.fromParts("clodhub-reminder", id, null))
            return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        // Exact when the application may set exact alarms; otherwise the system may deliver it a few minutes late.
        private fun schedule(context: Context, reminder: ScheduledReminder) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            val at = reminder.at.toEpochMilli()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(context, reminder.id))
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(context, reminder.id))
            }
        }
    }
}

// Shows a reminder when its alarm goes off, and schedules the kept reminders again after a restart or an update.
class BookingReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            BookingReminders.ACTION_REMIND -> intent.data?.schemeSpecificPart?.let { BookingReminders.show(context, it) }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> BookingReminders.restore(context)
        }
    }
}
