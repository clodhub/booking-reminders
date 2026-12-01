@file:Suppress("UNCHECKED_CAST")

import com.clodhub.reminders.BookingRemindersSettings
import com.clodhub.reminders.LONGEST_LEAD_MINUTES
import com.clodhub.reminders.PlannedReminder
import com.clodhub.reminders.ReminderBooking
import com.clodhub.reminders.ScheduledReminder
import com.clodhub.reminders.ScheduledReminders
import com.clodhub.reminders.reminderId
import com.clodhub.reminders.reminderPlan
import java.io.File
import java.time.Instant
import kotlin.system.exitProcess

// Runs the shared fixtures (tests/fixtures/reminder-plans.json) against the Kotlin plan and settings on the JVM, then
// the kept-reminder text that BookingReminders writes. Run from the package root.
fun check(condition: Boolean, message: String) {
    if (!condition) { System.err.println("FAILED: $message"); exitProcess(1) }
}

fun refused(block: () -> Unit): Boolean = try { block(); false } catch (error: IllegalArgumentException) { true }

fun main() {
    val fixture = Json.parse(File("tests/fixtures/reminder-plans.json").readText()) as Map<String, Any?>
    var assertions = 0
    for (item in fixture["plans"] as List<Map<String, Any?>>) {
        val name = item["name"] as String
        val bookings = (item["bookings"] as List<Map<String, Any?>>).map {
            ReminderBooking(it["id"] as String, it["status"] as String, Instant.parse(it["startsAt"] as String))
        }
        val leads = (item["leadMinutes"] as List<Long>).map { it.toInt() }
        val plan = reminderPlan(bookings, leads, Instant.parse(item["now"] as String))
        val expected = (item["plan"] as List<Map<String, Any?>>).map {
            PlannedReminder(it["id"] as String, it["bookingId"] as String, (it["minutes"] as Long).toInt(), Instant.parse(it["at"] as String))
        }
        check(plan == expected, "$name: ${plan.map { "${it.id} ${it.at}" }}")
        assertions++
    }
    for (item in fixture["settings"] as List<Map<String, Any?>>) {
        val name = item["name"] as String
        val raw = item["raw"] as Map<String, String>
        val expected = item["settings"] as Map<String, Long>?
        if (expected == null) {
            check(refused { BookingRemindersSettings.from(raw) }, "$name is refused")
        } else {
            val settings = BookingRemindersSettings.from(raw)
            check(settings == BookingRemindersSettings(expected.getValue("firstLeadMinutes").toInt(), expected.getValue("secondLeadMinutes").toInt()), name)
            check(settings.leadMinutes == (item["leadMinutes"] as List<Long>).map { it.toInt() }, "$name: lead minutes ${settings.leadMinutes}")
        }
        assertions++
    }
    for (row in fixture["reminderIds"] as List<List<Any?>>) {
        check(reminderId(row[0] as String, (row[1] as Long).toInt()) == row[2], "reminder id $row")
        assertions++
    }

    // Before installation the settings template still holds its placeholders, which take the defaults.
    check(BookingRemindersSettings.installed() == BookingRemindersSettings.DEFAULTS, "installed settings before rendering")
    val now = Instant.parse("2027-02-20T10:00:00Z")
    val booking = ReminderBooking("6a1f00000000000000000003", "confirmed", Instant.parse("2027-03-01T08:00:00Z"))
    for (leads in listOf(listOf(0), listOf(-5), listOf(LONGEST_LEAD_MINUTES + 1))) check(refused { reminderPlan(listOf(booking), leads, now) }, "lead $leads is refused")
    check(refused { reminderPlan(listOf(booking.copy(id = "")), listOf(120), now) }, "an empty booking id is refused")
    check(refused { reminderId("x", 0) } && refused { reminderId("", 120) }, "reminder id limits")

    // The kept list survives a restart: texts keep their line breaks and lose only control characters.
    val kept = listOf(
        ScheduledReminder("booking-a-1440", "a", Instant.parse("2027-02-28T08:00:00Z"), "Example Shop", "Mañana a las 09:00:\nServicio de ejemplo 1"),
        ScheduledReminder("booking-b-120", "b", Instant.parse("2027-02-21T08:00:00Z"), "Tab\there", "Bell\u0007 and \u001Eseparators\u001F"),
    )
    val decoded = ScheduledReminders.decode(ScheduledReminders.encode(kept))
    check(decoded[0] == kept[0], "first kept reminder: ${decoded[0]}")
    check(decoded[1] == kept[1].copy(title = "Tabhere", body = "Bell and separators"), "second kept reminder: ${decoded[1]}")
    check(ScheduledReminders.decode(null).isEmpty() && ScheduledReminders.decode("").isEmpty(), "nothing kept")
    check(ScheduledReminders.decode("broken\u001Erecord").isEmpty(), "unreadable records are left out")
    check(ScheduledReminders.due(kept, Instant.parse("2027-02-22T00:00:00Z")).map { it.id } == listOf("booking-a-1440"), "only reminders still to come are scheduled again")
    check(ScheduledReminders.due(kept, now).map { it.id } == listOf("booking-b-120", "booking-a-1440"), "in time order")
    assertions += 11
    println("booking-reminders Kotlin checks passed: $assertions assertions")
}
