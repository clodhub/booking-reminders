# Booking reminders component

## Purpose and facilities
`booking-reminders` reminds a customer of each confirmed booking with a local notification on their own iPhone, iPad, Mac or Android device, so no server sends anything. One plan decides the reminders on every platform: for each confirmed booking and each lead time, a reminder at the start less the lead time, leaving out times already past and bookings in any other state, the soonest 60 only (iOS keeps at most 64 pending notifications for an app), in time order. The plan is written in TypeScript, Swift and Kotlin and each language's check runs the same fixtures. On Apple devices `BookingReminders` schedules it with `UNUserNotificationCenter`; on Android with `AlarmManager`, showing each reminder through `NotificationManager` and scheduling the kept reminders again after a restart. The website uses the plan only (an email reminder would need scheduled jobs on the server). The component never talks to a server: the application passes in the bookings its server answered and the texts in the customer's language. Not on Apple TV, which has no notification texts.

Facilities: `booking-reminders` (The reminders a customer's confirmed bookings need, scheduled as local notifications and removed when a booking is cancelled).

## User inputs
`firstLeadMinutes` (default 1440, a day) and `secondLeadMinutes` (default 120, two hours): how long before a booking each reminder appears, from 1 to 40320 minutes (four weeks); 0 turns one off. Two settings rather than one list, since no clod string grammar holds a value such as `1440 120`.

- `firstLeadMinutes` (integer; optional; default `1440`)
- `secondLeadMinutes` (integer; optional; default `120`)

## Artefacts and dependencies
`component.json` maps every `implementation/` source into `components/booking-reminders/`:

- `implementation/android/src/main/AndroidManifest.xml` -> `components/booking-reminders/android/src/main/AndroidManifest.xml`
- `implementation/android/src/main/java/com/clodhub/reminders/BookingReminders.kt` -> `components/booking-reminders/android/src/main/java/com/clodhub/reminders/BookingReminders.kt`
- `implementation/android/src/main/java/com/clodhub/reminders/ReminderPlan.kt` -> `components/booking-reminders/android/src/main/java/com/clodhub/reminders/ReminderPlan.kt`
- `implementation/android/src/main/java/com/clodhub/reminders/ScheduledReminders.kt` -> `components/booking-reminders/android/src/main/java/com/clodhub/reminders/ScheduledReminders.kt`
- `implementation/android/src/main/java/com/clodhub/reminders/Settings.kt` -> `components/booking-reminders/android/src/main/java/com/clodhub/reminders/Settings.kt`
- `implementation/apple/Sources/BookingReminderPlan.swift` -> `components/booking-reminders/apple/Sources/BookingReminderPlan.swift`
- `implementation/apple/Sources/BookingReminders.swift` -> `components/booking-reminders/apple/Sources/BookingReminders.swift`
- `implementation/apple/Sources/BookingRemindersRawSettings.swift` -> `components/booking-reminders/apple/Sources/BookingRemindersRawSettings.swift`
- `implementation/web/index.ts` -> `components/booking-reminders/web/index.ts`
- `implementation/web/reminders.ts` -> `components/booking-reminders/web/reminders.ts`
- `implementation/web/settings.ts` -> `components/booking-reminders/web/settings.ts`

Dependencies: none.
`tools.lock.json` pins verification tools: node 26.5, python3 3.12, swiftc 6.4, xcrun 72, gradle 9.5, java 26.0, sdkmanager 22.0. Licence: `Apache-2.0` (`LICENCE`, `NOTICE`).

## Provided interfaces
- `interfaces/booking-reminders.json` defines `booking-reminders` (com.clodhub/booking-reminders) version 1.0.0.

## Required interfaces
None.

## Integration
Apple: `let reminders = BookingReminders(leadMinutes: try BookingRemindersSettings.installed().leadMinutes)`; ask once with `try await reminders.authorize()` (after the first booking, not at launch); after every change to the wallet's bookings call `try await reminders.replaceAll(bookings) { reminder in ReminderText(title:body:) }` with `ReminderBooking(id:status:startsAt:)` from each booking's answer; call `await reminders.cancel(bookingId:)` when the customer cancels. A tapped reminder carries the booking id in `userInfo["bookingId"]`. Android: `BookingReminders(context, BookingRemindersSettings.installed().leadMinutes, channelName = <text>)`, then the same `replaceAll` and `cancel`; the application asks for `POST_NOTIFICATIONS` on Android 13 and later and adds the lines of `android/src/main/AndroidManifest.xml` (the receiver with `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED`, and the `RECEIVE_BOOT_COMPLETED` permission) to its manifest, since android-host joins only a component's sources and resources; a tapped reminder opens the launch activity with the extra `BookingReminders.EXTRA_BOOKING_ID`. Web: `reminderPlan(bookings, leadMinutes(installedSettings()), new Date())` shows what the apps would send.

## Visual definition and connected examples
`visual/definition.json` maps its ports to the provided and required interfaces. `visual/examples/connected.json` connects the component to an illustrative application consumer. Both image formats and a text description are retained under `visual/output/`.

## Infrastructure
No service, account or network. Reminders live in the device's notification scheduler; on Android the reminders and their texts are also kept in the application's private preferences (`com.clodhub.reminders`) until shown.

## Verification
Required-local: `node --test tests/web.test.ts` runs the shared fixtures (`tests/fixtures/reminder-plans.json`: 11 plans, 11 settings, 3 reminder ids), the three settings templates (TypeScript, Swift and Kotlin), the refusals of programming mistakes, and the example. Platform: `python3 tests/native.py apple` compiles the Swift with `tests/apple/main.swift` for this Mac and runs the same fixtures and `BookingReminders` against a notification center double (authorization, scheduling with time-interval triggers, stale requests removed while the application's own stay, cancel of pending and delivered reminders), then type-checks the sources for the iOS simulator, Mac Catalyst and the Apple TV simulator (where `BookingReminders` is left out). `python3 tests/native.py android` builds `tests/android/gradle` with Gradle: every Kotlin source, `BookingReminders` and its receiver compiled against the Android SDK's `android.jar` (platform 36), then runs the same fixtures and the kept-reminder text on the JVM; it needs the Android SDK (found through `sdkmanager`) and downloads the Kotlin Gradle plugin when Gradle's cache lacks it. No notification is shown by any check: the system schedulers run only in the application.

- `node --test tests/web.test.ts` (web, required-local; tools: node 26.5)
- `python3 tests/native.py apple` (apple, platform; tools: python3 3.12, swiftc 6.4, xcrun 72)
- `python3 tests/native.py android` (android, platform; tools: python3 3.12, gradle 9.5, java 26.0, sdkmanager 22.0)

## Scenarios and presentation
A customer books a Relaxing Massage at Example Studio for 1 March at 09:00 (Madrid). The app schedules a reminder for 28 February at 09:00 and one for 1 March at 07:00. The customer cancels: both disappear. The phone restarts the evening before: on Android the receiver schedules the morning reminder again. An owner who wants one reminder two days ahead sets `firstLeadMinutes` to 2880 and `secondLeadMinutes` to 0.

## Updates and removal
Patch updates replace the files only. The component keeps no data beyond the scheduled reminders, which the next `replaceAll` rebuilds from the bookings. Removal deletes the files; the application removes its receiver lines and calls `cancel` for each booking first, or the reminders already scheduled still appear.
