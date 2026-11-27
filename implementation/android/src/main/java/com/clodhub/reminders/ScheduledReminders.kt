package com.clodhub.reminders

import java.time.Instant

// A reminder with its texts, kept on the device so it can be scheduled again after a restart.
internal data class ScheduledReminder(val id: String, val bookingId: String, val at: Instant, val title: String, val body: String)

// The kept list as one text: a record per reminder, fields apart. Both separators are control characters, which
// are removed from the texts first.
internal object ScheduledReminders {
    private const val RECORD = '\u001E'
    private const val FIELD = '\u001F'

    private fun clean(text: String) = text.filter { it >= ' ' || it == '\n' }

    fun encode(reminders: List<ScheduledReminder>): String =
        reminders.joinToString(RECORD.toString()) { item ->
            listOf(clean(item.id), clean(item.bookingId), item.at.toEpochMilli().toString(), clean(item.title), clean(item.body)).joinToString(FIELD.toString())
        }

    // A record that cannot be read is left out.
    fun decode(text: String?): List<ScheduledReminder> {
        if (text.isNullOrEmpty()) return emptyList()
        return text.split(RECORD).mapNotNull { record ->
            val fields = record.split(FIELD)
            val millis = fields.getOrNull(2)?.toLongOrNull()
            if (fields.size != 5 || fields[0].isEmpty() || millis == null) null
            else ScheduledReminder(fields[0], fields[1], Instant.ofEpochMilli(millis), fields[3], fields[4])
        }
    }

    // The reminders still to come, in time order: what a restart schedules again.
    fun due(reminders: List<ScheduledReminder>, now: Instant): List<ScheduledReminder> =
        reminders.filter { it.at.isAfter(now) }.sortedWith(compareBy<ScheduledReminder> { it.at }.thenBy { it.id })
}
