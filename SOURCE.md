# Source mapping

Reference revision: `219d7dc979278f850fe0efd83c5e11eee26c3217` of `george-mcintyre/totalsculpt` (the totalsculpt.com web monorepo). Paths below are relative to that repository's root.

The source has no apps and sends no reminders: a customer gets only the confirmation email with its cancel link (`web/apps/beauty-center/src/lib/email-reservation.ts:38,284-286`, `web/apps/beauty-center/src/lib/reservation-fulfilment.ts:73`). Every file is new, over a booking's `id`, `status` and `startsAt`.

- `implementation/web/reminders.ts`: new; the plan (a reminder per confirmed booking and lead time, times not after now left out, a booking id once, the soonest 60 because iOS keeps 64 pending notifications, time then id order) and the settings with their checks.
- `implementation/web/settings.ts`, `implementation/apple/Sources/BookingRemindersRawSettings.swift`, `implementation/android/src/main/java/com/clodhub/reminders/Settings.kt`: new; the settings templates clod renders at install, one per platform, every placeholder in double quotes.
- `implementation/web/index.ts`: new; the entry module.
- `implementation/apple/Sources/BookingReminderPlan.swift`, `implementation/android/src/main/java/com/clodhub/reminders/ReminderPlan.kt`: new; the same plan and settings in Swift and Kotlin, run against the same fixtures.
- `implementation/apple/Sources/BookingReminders.swift`: new; scheduling through `UNUserNotificationCenter` with time-interval triggers, behind the `ReminderCenter` protocol; left out on Apple TV.
- `implementation/android/src/main/java/com/clodhub/reminders/BookingReminders.kt`, `ScheduledReminders.kt`: new; one `AlarmManager` alarm per reminder, `NotificationManager` and a channel, the reminders and texts kept in private preferences, and `BookingReminderReceiver`, which shows a reminder and schedules the kept ones again after a restart or an update.
- `implementation/android/src/main/AndroidManifest.xml`: new; the lines the application adds to its own manifest.
- Left behind: email reminders sent by the server, which need scheduled jobs that site-host cannot run yet.
- `tests/web.test.ts`, `tests/apple/main.swift`, `tests/android/Main.kt`, `tests/android/Json.kt`, `tests/android/gradle/*`, `tests/native.py`, `tests/fixtures/reminder-plans.json`, `examples/consumer.ts`: new; `tests/render.ts` from memory-records.
