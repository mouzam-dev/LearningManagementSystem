import Foundation

/// Works out daily lessons: how much of the book goes on each day, and which days those are. No state and no views.
enum QaidaPlanner {
    /// A day of the plan: part of the items, or a day left free.
    struct Day: Equatable, Identifiable {
        var date: Date
        /// nil on a day off.
        var items: Range<Int>?
        var id: Date { date }
    }

    /// Where a day's lesson ends when it starts at `start`. It takes about `amount`, stays within one book lesson when
    /// it can, and does not leave a scrap of that lesson for the day after.
    static func end(from start: Int, amount: Int, weights: [Int], groups: [Int], strict: Bool = false) -> Int {
        var end = start, total = 0
        while end < weights.count {
            let scrap = max(1, amount / 3)
            if end > start, groups[end] != groups[end - 1], strict || total > scrap { break }
            if end > start, total + weights[end] > amount {
                // Take the last few of the book lesson along.
                var rest = 0, last = end
                while last < weights.count, groups[last] == groups[end], rest <= scrap { rest += weights[last]; last += 1 }
                let finished = last == weights.count || groups[last] != groups[end]
                return finished && rest <= scrap && groups[end] == groups[end - 1] ? last : end
            }
            total += weights[end]
            end += 1
        }
        return end
    }

    /// `count` lessons from `first` on. Weekly days off and days that already have a lesson are passed over;
    /// `skipped` days are listed as free. `amounts` overrides the amount of single days.
    static func days(count: Int, from first: Date, weights: [Int], groups: [Int], amount: Int, amounts: [Date: Int] = [:],
                     daysOff: Set<Int>, taken: Set<Date> = [], skipped: Set<Date> = [], strict: Bool = false, calendar: Calendar = .current) -> [Day] {
        guard daysOff.count < 7 else { return [] }
        var result: [Day] = [], date = calendar.startOfDay(for: first), at = 0, made = 0
        while made < count, at < weights.count {
            if skipped.contains(date) {
                result.append(Day(date: date))
            } else if !taken.contains(date), !daysOff.contains(calendar.component(.weekday, from: date)) {
                let end = end(from: at, amount: max(1, amounts[date] ?? amount), weights: weights, groups: groups, strict: strict)
                result.append(Day(date: date, items: at..<end))
                at = end
                made += 1
            }
            date = following(date, calendar)
        }
        return result
    }

    /// The days `count` lessons move to: those they already have after `day` (or on it, when `including`), then the
    /// practice days that follow.
    static func slots(_ count: Int, after day: Date, including: Bool, planned: [Date], daysOff: Set<Int>,
                      calendar: Calendar = .current) -> [Date] {
        let day = calendar.startOfDay(for: day)
        var slots = Set(planned.map { calendar.startOfDay(for: $0) }.filter { $0 > day })
        func practises(_ date: Date) -> Bool { daysOff.count >= 7 || !daysOff.contains(calendar.component(.weekday, from: date)) }
        if including { slots.insert(day) }
        var date = slots.max() ?? day
        while slots.count < count {
            date = following(date, calendar)
            if practises(date) { slots.insert(date) }
        }
        return Array(slots.sorted().prefix(count))
    }

    static func following(_ date: Date, _ calendar: Calendar = .current) -> Date {
        calendar.startOfDay(for: calendar.date(byAdding: .day, value: 1, to: date) ?? date.addingTimeInterval(86400))
    }
}
