import Foundation

/// «Итоги года»: всё считается на телефоне из журнала событий, кейсов и чатов. На сервер ничего не уходит.
struct RecapStats: Equatable {
    var year: Int
    var filesAdded: Int
    var totalFiles: Int
    var totalBytes: Int64
    var casesCount: Int
    var unlocks: Int
    var locks: Int
    var topCaseName: String?
    var topCaseUnlocks: Int
    var busiestMonth: Int?          // 1…12
    var busiestMonthEvents: Int
    var logins: Int
    var failedAttempts: Int
    var score: Double
    var contacts: Int
    var verifiedContacts: Int

    /// Файлов «за год»: из журнала, а если он пуст (новый аккаунт, моки) — всего в кейсах.
    var filesHeadline: Int { filesAdded > 0 ? filesAdded : totalFiles }
}

enum RecapSeason {
    /// Итоги показываются на главной с 1 декабря по 15 января.
    static func isOpen(_ now: Date = Date()) -> Bool {
        let c = Calendar.current.dateComponents([.month, .day], from: now)
        return c.month == 12 || (c.month == 1 && (c.day ?? 1) <= 15)
    }
    /// Какой год подводим: в январе — прошедший.
    static func year(_ now: Date = Date()) -> Int {
        let c = Calendar.current.dateComponents([.year, .month], from: now)
        return (c.month == 1 ? (c.year ?? 2026) - 1 : (c.year ?? 2026))
    }
}

@MainActor
enum RecapBuilder {
    static func build(store: AppStore, now: Date = Date()) async -> RecapStats {
        let year = RecapSeason.year(now)
        let cal = Calendar.current
        let events = ((try? await store.repo.auditLog(limit: 2000)) ?? [])
            .filter { cal.component(.year, from: $0.at) == year }

        func count(_ k: AuditKind) -> Int { events.filter { $0.kind == k }.count }

        var perCase: [String: Int] = [:]
        for e in events where e.kind == .caseUnlocked { if let n = e.caseName { perCase[n, default: 0] += 1 } }
        let top = perCase.max { $0.value < $1.value }

        var perMonth: [Int: Int] = [:]
        for e in events { perMonth[cal.component(.month, from: e.at), default: 0] += 1 }
        let busiest = perMonth.max { $0.value < $1.value }

        let threads = await store.chat.threads()
        let cases = store.cases
        let biggest = cases.max { $0.fileCount < $1.fileCount }

        return RecapStats(
            year: year,
            filesAdded: count(.fileAdded),
            totalFiles: cases.reduce(0) { $0 + $1.fileCount },
            totalBytes: store.storage?.usedBytes ?? cases.reduce(0) { $0 + $1.bytes },
            casesCount: cases.count,
            unlocks: count(.caseUnlocked),
            locks: count(.caseLocked),
            topCaseName: top?.key ?? biggest?.name,
            topCaseUnlocks: top?.value ?? 0,
            busiestMonth: busiest?.key,
            busiestMonthEvents: busiest?.value ?? 0,
            logins: count(.login),
            failedAttempts: count(.loginFailed) + count(.unlockFailed),
            score: store.securityScore,
            contacts: threads.count,
            verifiedContacts: threads.filter { $0.contact.verified }.count)
    }
}
