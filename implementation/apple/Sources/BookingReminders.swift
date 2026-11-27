#if canImport(UserNotifications) && !os(tvOS)
import Foundation
import UserNotifications

// What a reminder says, already in the customer's language.
public struct ReminderText: Equatable, Sendable {
    public var title: String
    public var body: String

    public init(title: String, body: String) {
        self.title = title
        self.body = body
    }
}

// The parts of UNUserNotificationCenter that BookingReminders uses, so a check can pass its own.
public protocol ReminderCenter: AnyObject {
    func requestAuthorization(options: UNAuthorizationOptions) async throws -> Bool
    func reminderAuthorization() async -> UNAuthorizationStatus
    func pendingNotificationRequests() async -> [UNNotificationRequest]
    func add(_ request: UNNotificationRequest) async throws
    func removePendingNotificationRequests(withIdentifiers identifiers: [String])
    func removeDeliveredNotifications(withIdentifiers identifiers: [String])
}

extension UNUserNotificationCenter: ReminderCenter {
    public func reminderAuthorization() async -> UNAuthorizationStatus { await notificationSettings().authorizationStatus }
}

// Local notifications before each confirmed booking. Every request it makes has an id starting "booking-"; other
// requests of the application are left alone.
public final class BookingReminders {
    public static let userInfoBookingKey = "bookingId"
    private let center: ReminderCenter
    private let leadMinutes: [Int]
    private let now: () -> Date

    // leadMinutes: usually try BookingRemindersSettings.installed().leadMinutes.
    public init(center: ReminderCenter = UNUserNotificationCenter.current(), leadMinutes: [Int], now: @escaping () -> Date = Date.init) {
        self.center = center
        self.leadMinutes = leadMinutes
        self.now = now
    }

    // Asks the person, once, to allow alerts and sounds; true when reminders may be shown.
    public func authorize() async throws -> Bool {
        try await center.requestAuthorization(options: [.alert, .sound])
    }

    // Whether reminders may be shown now (allowed outright or provisionally).
    public func canNotify() async -> Bool {
        let status = await center.reminderAuthorization()
        return status == .authorized || status == .provisional
    }

    // Schedules the plan for these bookings, replacing every booking reminder scheduled before; returns the plan.
    @discardableResult
    public func replaceAll(_ bookings: [ReminderBooking], texts: (PlannedReminder) -> ReminderText) async throws -> [PlannedReminder] {
        let current = now()
        let plan = reminderPlan(bookings, leadMinutes: leadMinutes, now: current)
        let wanted = Set(plan.map(\.id))
        let stale = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix("booking-") && !wanted.contains($0) }
        if !stale.isEmpty { center.removePendingNotificationRequests(withIdentifiers: stale) }
        for reminder in plan {
            let text = texts(reminder)
            let content = UNMutableNotificationContent()
            content.title = text.title
            content.body = text.body
            content.sound = .default
            content.threadIdentifier = "booking-\(reminder.bookingId)"
            content.userInfo = [Self.userInfoBookingKey: reminder.bookingId]
            // An interval, not a calendar date, so the reminder keeps its instant when the device changes time zone.
            let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(1, reminder.at.timeIntervalSince(current)), repeats: false)
            try await center.add(UNNotificationRequest(identifier: reminder.id, content: content, trigger: trigger))
        }
        return plan
    }

    // Removes the booking's pending and delivered reminders, as when it is cancelled.
    public func cancel(bookingId: String) async {
        let prefix = "booking-\(bookingId)-"
        let ours: (String) -> Bool = { id in id.hasPrefix(prefix) && Int(id.dropFirst(prefix.count)) != nil }
        let pending = await center.pendingNotificationRequests().map(\.identifier).filter(ours)
        let known = leadMinutes.map { reminderId(bookingId: bookingId, minutes: $0) }
        let identifiers = Array(Set(pending + known)).sorted()
        center.removePendingNotificationRequests(withIdentifiers: identifiers)
        center.removeDeliveredNotifications(withIdentifiers: identifiers)
    }
}
#endif
