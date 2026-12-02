import Foundation

/// Counts how many Live Photos were made today, for the free daily limit.
@MainActor
final class UsageLimit: ObservableObject {
    static let shared = UsageLimit()

    /// How many free Live Photos people can make each day.
    static let freePerDay = 5

    @Published private(set) var usedToday = 0
    @Published private(set) var unlockedByAdToday = false

    var freeLeftToday: Int { max(0, Self.freePerDay - usedToday) }

    private let defaults = UserDefaults.standard

    private init() { refresh() }

    /// Re-reads today's numbers (the count starts again each day at midnight).
    func refresh() {
        let today = Self.todayString()
        usedToday = defaults.string(forKey: "usageDay") == today ? defaults.integer(forKey: "usageCount") : 0
        unlockedByAdToday = defaults.string(forKey: "adUnlockDay") == today
    }

    func canConvert(hasUnlimited: Bool) -> Bool {
        refresh()
        return hasUnlimited || unlockedByAdToday || usedToday < Self.freePerDay
    }

    func recordConversion() {
        refresh()
        defaults.set(Self.todayString(), forKey: "usageDay")
        defaults.set(usedToday + 1, forKey: "usageCount")
        refresh()
    }

    /// After watching an ad: no limit for the rest of today.
    func unlockForRestOfToday() {
        defaults.set(Self.todayString(), forKey: "adUnlockDay")
        refresh()
    }

    private static func todayString() -> String {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = .current
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: Date())
    }
}
