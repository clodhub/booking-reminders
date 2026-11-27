package com.clodhub.reminders

import java.time.Instant

// A booking reduced to what a reminder needs.
data class ReminderBooking(val id: String, val status: String, val startsAt: Instant)

data class PlannedReminder(val id: String, val bookingId: String, val minutes: Int, val at: Instant)

// What a reminder says, already in the customer's language.
data class ReminderText(val title: String, val body: String)

// The same plan on every platform: iOS keeps at most 64 pending notifications for an app.
const val MAXIMUM_REMINDERS = 60

// The longest lead time: four weeks.
const val LONGEST_LEAD_MINUTES = 40_320

// The notification id of one reminder: booking-<booking id>-<minutes before the start>.
fun reminderId(bookingId: String, minutes: Int): String {
    require(bookingId.isNotEmpty()) { "bookingId is empty" }
    require(minutes in 1..LONGEST_LEAD_MINUTES) { "minutes is a whole number from 1 to $LONGEST_LEAD_MINUTES" }
    return "booking-$bookingId-$minutes"
}

// The reminders to schedule now: one per confirmed booking and lead time, at the start less the lead time. Times not
// after `now` and bookings in any other state are left out; a booking id given twice counts once (the first). The
// soonest MAXIMUM_REMINDERS come back in time order, ties in reminder id order.
fun reminderPlan(bookings: List<ReminderBooking>, leadMinutes: List<Int>, now: Instant): List<PlannedReminder> {
    val leads = mutableListOf<Int>()
    for (minutes in leadMinutes) {
        require(minutes in 1..LONGEST_LEAD_MINUTES) { "each lead time is a whole number of minutes from 1 to $LONGEST_LEAD_MINUTES" }
        if (minutes !in leads) leads.add(minutes)
    }
    val seen = mutableSetOf<String>()
    val plan = mutableListOf<PlannedReminder>()
    for (booking in bookings) {
        require(booking.id.isNotEmpty()) { "every booking has a non-empty id" }
        if (!seen.add(booking.id) || booking.status != "confirmed") continue
        for (minutes in leads) {
            val at = booking.startsAt.minusSeconds(minutes * 60L)
            if (at.isAfter(now)) plan.add(PlannedReminder(reminderId(booking.id, minutes), booking.id, minutes, at))
        }
    }
    return plan.sortedWith(compareBy<PlannedReminder> { it.at }.thenBy { it.id }).take(MAXIMUM_REMINDERS)
}

data class BookingRemindersSettings(val firstLeadMinutes: Int, val secondLeadMinutes: Int) {
    // The lead times the settings ask for, first then second, without 0 (off) and without a repeat.
    val leadMinutes: List<Int>
        get() = listOf(firstLeadMinutes, secondLeadMinutes).filter { it > 0 }.distinct()

    companion object {
        val DEFAULTS = BookingRemindersSettings(firstLeadMinutes = 1440, secondLeadMinutes = 120)

        // Converts rendered settings; a value still in its {{name}} form, as in the source before installation, takes
        // the default. Throws IllegalArgumentException for a value out of range.
        fun from(raw: Map<String, String>): BookingRemindersSettings {
            fun value(name: String, fallback: Int): Int {
                val given = raw[name] ?: return fallback
                if (given.startsWith("{{") && given.endsWith("}}")) return fallback
                val number = if (given.isNotEmpty() && given.all { it in '0'..'9' }) given.toIntOrNull() else null
                require(number != null && number in 0..LONGEST_LEAD_MINUTES) { "$name is a whole number of minutes from 0 (no reminder) to $LONGEST_LEAD_MINUTES" }
                return number
            }
            return BookingRemindersSettings(value("firstLeadMinutes", DEFAULTS.firstLeadMinutes), value("secondLeadMinutes", DEFAULTS.secondLeadMinutes))
        }

        // The settings clod rendered at install.
        fun installed(): BookingRemindersSettings = from(rawSettings)
    }
}
