import Foundation
import UserNotifications

// Runs the shared fixtures (tests/fixtures/reminder-plans.json) against the Swift plan and settings, then drives
// BookingReminders with a notification center double. Run from the package root.
func check(_ condition: Bool, _ message: String) {
    if !condition { FileHandle.standardError.write(Data("FAILED: \(message)\n".utf8)); exit(1) }
}

let instants = ISO8601DateFormatter()
instants.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
func instant(_ value: Any?) -> Date { instants.date(from: value as! String)! }
func text(_ date: Date) -> String { instants.string(from: date) }

let fixture = try JSONSerialization.jsonObject(with: Data(contentsOf: URL(fileURLWithPath: "tests/fixtures/reminder-plans.json"))) as! [String: Any]
var assertions = 0

for item in fixture["plans"] as! [[String: Any]] {
    let name = item["name"] as! String
    let bookings = (item["bookings"] as! [[String: Any]]).map {
        ReminderBooking(id: $0["id"] as! String, status: $0["status"] as! String, startsAt: instant($0["startsAt"]))
    }
    let plan = reminderPlan(bookings, leadMinutes: item["leadMinutes"] as! [Int], now: instant(item["now"]))
    let expected = (item["plan"] as! [[String: Any]]).map {
        PlannedReminder(id: $0["id"] as! String, bookingId: $0["bookingId"] as! String, minutes: $0["minutes"] as! Int, at: instant($0["at"]))
    }
    check(plan == expected, "\(name): \(plan.map { "\($0.id) \(text($0.at))" })")
    assertions += 1
}

for item in fixture["settings"] as! [[String: Any]] {
    let name = item["name"] as! String
    let raw = item["raw"] as! [String: String]
    if let expected = item["settings"] as? [String: Int] {
        let settings = try BookingRemindersSettings.from(raw)
        check(settings == BookingRemindersSettings(firstLeadMinutes: expected["firstLeadMinutes"]!, secondLeadMinutes: expected["secondLeadMinutes"]!), name)
        check(settings.leadMinutes == item["leadMinutes"] as! [Int], "\(name): lead minutes \(settings.leadMinutes)")
    } else {
        check((try? BookingRemindersSettings.from(raw)) == nil, "\(name) is refused")
    }
    assertions += 1
}

for row in fixture["reminderIds"] as! [[Any]] {
    check(reminderId(bookingId: row[0] as! String, minutes: row[1] as! Int) == row[2] as! String, "reminder id \(row)")
    assertions += 1
}

// Before installation the settings template still holds its placeholders, which take the defaults.
check(try BookingRemindersSettings.installed() == .defaults, "installed settings before rendering")

final class CenterDouble: ReminderCenter {
    var pending: [UNNotificationRequest] = []
    var delivered: [String] = []
    var asked: UNAuthorizationOptions = []
    var status: UNAuthorizationStatus = .notDetermined
    func requestAuthorization(options: UNAuthorizationOptions) async throws -> Bool { asked = options; status = .authorized; return true }
    func reminderAuthorization() async -> UNAuthorizationStatus { status }
    func pendingNotificationRequests() async -> [UNNotificationRequest] { pending }
    func add(_ request: UNNotificationRequest) async throws {
        pending.removeAll { $0.identifier == request.identifier }
        pending.append(request)
    }
    func removePendingNotificationRequests(withIdentifiers identifiers: [String]) { pending.removeAll { identifiers.contains($0.identifier) } }
    func removeDeliveredNotifications(withIdentifiers identifiers: [String]) { delivered.removeAll { identifiers.contains($0) } }
}

let center = CenterDouble()
let now = instant("2027-02-20T10:00:00.000Z")
let reminders = BookingReminders(center: center, leadMinutes: [1440, 120], now: { now })
check(await reminders.canNotify() == false, "not yet allowed")
check(try await reminders.authorize() && center.asked == [.alert, .sound], "asks for alerts and sounds")
check(await reminders.canNotify(), "allowed")

let other = UNNotificationRequest(identifier: "promotion-7", content: UNMutableNotificationContent(), trigger: nil)
center.pending = [other, UNNotificationRequest(identifier: "booking-gone-120", content: UNMutableNotificationContent(), trigger: nil)]
let massage = ReminderBooking(id: "6a1f00000000000000000003", status: "confirmed", startsAt: instant("2027-03-01T08:00:00.000Z"))
let facial = ReminderBooking(id: "6a1f00000000000000000004", status: "confirmed", startsAt: instant("2027-02-25T16:30:00.000Z"))
let plan = try await reminders.replaceAll([massage, facial]) { reminder in
    ReminderText(title: "Example Studio", body: reminder.minutes == 1440 ? "Tomorrow: your booking" : "In two hours: your booking")
}
check(plan.map(\.id) == ["booking-6a1f00000000000000000004-1440", "booking-6a1f00000000000000000004-120",
                         "booking-6a1f00000000000000000003-1440", "booking-6a1f00000000000000000003-120"], "plan \(plan.map(\.id))")
check(center.pending.map(\.identifier).sorted() == (plan.map(\.id) + ["promotion-7"]).sorted(), "stale booking reminders go, others stay")
let first = center.pending.first { $0.identifier == "booking-6a1f00000000000000000004-1440" }!
check(first.content.title == "Example Studio" && first.content.body == "Tomorrow: your booking", "texts come from the application")
check(first.content.userInfo[BookingReminders.userInfoBookingKey] as? String == facial.id, "the booking id travels with the notification")
let interval = (first.trigger as! UNTimeIntervalNotificationTrigger).timeInterval
check(interval == instant("2027-02-24T16:30:00.000Z").timeIntervalSince(now) && !first.trigger!.repeats, "fires once, at the planned instant")

let cancelledFacial = ReminderBooking(id: facial.id, status: "cancelled", startsAt: facial.startsAt)
try await reminders.replaceAll([massage, cancelledFacial]) { _ in ReminderText(title: "t", body: "b") }
check(center.pending.map(\.identifier).sorted() == ["booking-6a1f00000000000000000003-120", "booking-6a1f00000000000000000003-1440", "promotion-7"],
      "a cancelled booking's reminders go at the next replaceAll")

center.delivered = ["booking-6a1f00000000000000000003-1440", "booking-6a1f00000000000000000003-1440x", "promotion-7"]
await reminders.cancel(bookingId: massage.id)
check(center.pending.map(\.identifier) == ["promotion-7"], "cancel removes the booking's pending reminders")
check(center.delivered == ["booking-6a1f00000000000000000003-1440x", "promotion-7"], "cancel removes the booking's delivered reminders only")
assertions += 10
print("booking-reminders Swift checks passed: \(assertions) assertions")
