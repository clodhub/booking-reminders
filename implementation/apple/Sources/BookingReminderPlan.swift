import Foundation

// A booking reduced to what a reminder needs.
public struct ReminderBooking: Equatable, Sendable {
    public var id: String
    public var status: String
    public var startsAt: Date

    public init(id: String, status: String, startsAt: Date) {
        self.id = id
        self.status = status
        self.startsAt = startsAt
    }
}

public struct PlannedReminder: Equatable, Sendable {
    public var id: String
    public var bookingId: String
    public var minutes: Int
    public var at: Date

    public init(id: String, bookingId: String, minutes: Int, at: Date) {
        self.id = id
        self.bookingId = bookingId
        self.minutes = minutes
        self.at = at
    }

    // iOS keeps at most 64 pending local notifications for an app; the plan leaves four for the application's own.
    public static let maximumPending = 60
    // The longest lead time: four weeks.
    public static let longestLeadMinutes = 40_320
}

// The notification id of one reminder: booking-<booking id>-<minutes before the start>.
public func reminderId(bookingId: String, minutes: Int) -> String {
    precondition(!bookingId.isEmpty, "bookingId is empty")
    precondition((1...PlannedReminder.longestLeadMinutes).contains(minutes), "minutes is out of range")
    return "booking-\(bookingId)-\(minutes)"
}

// The reminders to schedule now: one per confirmed booking and lead time, at the start less the lead time. Times not
// after `now` and bookings in any other state are left out; a booking id given twice counts once (the first). The
// soonest PlannedReminder.maximumPending come back in time order, ties in reminder id order.
public func reminderPlan(_ bookings: [ReminderBooking], leadMinutes: [Int], now: Date) -> [PlannedReminder] {
    var leads: [Int] = []
    for minutes in leadMinutes {
        precondition((1...PlannedReminder.longestLeadMinutes).contains(minutes), "each lead time is 1 to 40320 minutes")
        if !leads.contains(minutes) { leads.append(minutes) }
    }
    var seen = Set<String>()
    var plan: [PlannedReminder] = []
    for booking in bookings {
        precondition(!booking.id.isEmpty, "every booking has an id")
        guard seen.insert(booking.id).inserted, booking.status == "confirmed" else { continue }
        for minutes in leads {
            let at = booking.startsAt.addingTimeInterval(-Double(minutes) * 60)
            if at > now {
                plan.append(PlannedReminder(id: reminderId(bookingId: booking.id, minutes: minutes), bookingId: booking.id, minutes: minutes, at: at))
            }
        }
    }
    plan.sort { $0.at != $1.at ? $0.at < $1.at : $0.id.utf16.lexicographicallyPrecedes($1.id.utf16) }
    return Array(plan.prefix(PlannedReminder.maximumPending))
}

public struct BookingRemindersSettings: Equatable, Sendable {
    public var firstLeadMinutes: Int
    public var secondLeadMinutes: Int

    public init(firstLeadMinutes: Int, secondLeadMinutes: Int) {
        self.firstLeadMinutes = firstLeadMinutes
        self.secondLeadMinutes = secondLeadMinutes
    }

    public static let defaults = BookingRemindersSettings(firstLeadMinutes: 1440, secondLeadMinutes: 120)

    public struct OutOfRange: Error, Equatable {
        public let setting: String
    }

    // Converts rendered settings; a value still in its {{name}} form, as in the source before installation, takes the default.
    public static func from(_ raw: [String: String]) throws -> BookingRemindersSettings {
        func value(_ name: String, _ fallback: Int) throws -> Int {
            guard let given = raw[name], !(given.hasPrefix("{{") && given.hasSuffix("}}")) else { return fallback }
            guard !given.isEmpty, given.allSatisfy({ $0.isASCII && $0.isNumber }), let number = Int(given),
                  (0...PlannedReminder.longestLeadMinutes).contains(number) else { throw OutOfRange(setting: name) }
            return number
        }
        return BookingRemindersSettings(firstLeadMinutes: try value("firstLeadMinutes", defaults.firstLeadMinutes),
                                        secondLeadMinutes: try value("secondLeadMinutes", defaults.secondLeadMinutes))
    }

    // The settings clod rendered at install.
    public static func installed() throws -> BookingRemindersSettings { try from(bookingRemindersRawSettings) }

    // The lead times the settings ask for, first then second, without 0 (off) and without a repeat.
    public var leadMinutes: [Int] {
        var result: [Int] = []
        for minutes in [firstLeadMinutes, secondLeadMinutes] where minutes > 0 && !result.contains(minutes) { result.append(minutes) }
        return result
    }
}
