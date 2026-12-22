import Foundation
import Observation

// What the family shares, read from the app's own stores and written back into them. The stores stay the one place
// lessons and results are kept; nothing here keeps a second copy.

/// A parent's comment on an attempt.
struct FamilyComment: Codable, Hashable, Identifiable {
    var id = UUID()
    var attempt: UUID
    var child: UUID
    var body: String
    var date = Date()
}

@MainActor @Observable
final class FamilyComments {
    static let shared = FamilyComments()

    private(set) var all: [FamilyComment] = []

    private static let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("Family", isDirectory: true).appendingPathComponent("comments.json")

    private init() {
        if let data = try? Data(contentsOf: Self.file) { all = (try? FamilyJSON.decoder.decode([FamilyComment].self, from: data)) ?? [] }
    }

    func comments(on attempt: UUID) -> [FamilyComment] { all.filter { $0.attempt == attempt }.sorted { $0.date < $1.date } }

    /// Adds a comment, or changes one. Only a parent comments.
    func save(_ comment: FamilyComment) {
        guard Family.canPlan else { return }
        all.removeAll { $0.id == comment.id }
        all.append(comment)
        write()
        FamilySync.shared.changed()
    }

    func delete(_ id: UUID) {
        guard Family.canPlan else { return }
        all.removeAll { $0.id == id }
        write()
        FamilySync.shared.changed()
    }

    /// Takes in comments written or deleted on another device.
    func merge(_ changed: [FamilyComment], removed: Set<UUID>) {
        guard !changed.isEmpty || !removed.isEmpty else { return }
        let ids = Set(changed.map(\.id)).union(removed)
        all.removeAll { ids.contains($0.id) }
        all += changed
        write()
    }

    private func write() {
        try? FileManager.default.createDirectory(at: Self.file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? FamilyJSON.encoder.encode(all).write(to: Self.file, options: .atomic)
    }
}

/// A child as the family shares them: everything but the id.
private struct ChildProfile: Codable {
    var name: String
    var age: Int?
    var relation: Child.Relation?
    var stage: Child.Stage?
    var stages: [Child.Stage]?

    init(_ child: Child) {
        (name, age, relation, stage, stages) = (child.name, child.age, child.relation, child.stage, child.stages)
    }

    func child(_ id: UUID) -> Child {
        Child(id: id, name: name, age: age, relation: relation, stage: stage, stages: stages)
    }
}

@MainActor
final class FamilyStores: FamilyLocal {
    static let shared = FamilyStores()

    private init() {}

    private static func text(_ id: UUID) -> String { id.uuidString.lowercased() }
    private static func unit(_ value: Double) -> JSONValue { .number(min(1, max(0, value.isFinite ? value : 0))) }

    /// The children this device answers for.
    private var shared: [Child] { Family.isPairedDevice ? ChildStore.shared.children : ChildStore.shared.all }

    // MARK: Reading

    func records() -> [FamilyRecord] {
        // On a child's own device this is only that child. On a parent's it is every child, also while one child's
        // profile is open there: those left out would be deleted for the whole family.
        let children = shared
        let known = Set(children.map(\.id))
        var records: [FamilyRecord] = []

        for child in children {
            let profile = ChildProfile(child), id = Self.text(child.id)
            records.append(FamilyRecord(type: "child", id: id, child: id, lesson: nil, stamp: familyStamp(profile), fromChild: false) { JSONValue.from(profile) })
        }

        let qaida = QaidaLessonStore.shared
        // A quick practice that was opened and never practised is not worth sharing.
        for lesson in qaida.lessons where lesson.childID.map(known.contains) ?? false && !(lesson.quick != nil && lesson.attempts.isEmpty) {
            let child = Self.text(lesson.childID!), id = Self.text(lesson.id)
            // The lesson without its results, which travel on their own, and without what is only half done here.
            var plan = lesson
            plan.attempts = []
            plan.started = nil
            records.append(FamilyRecord(type: "lesson", id: id, child: child, lesson: nil, stamp: familyStamp(plan), fromChild: lesson.quick != nil) {
                .object(["childId": .string(child), "kind": .string("qaida"), "due": lesson.due.map { .string(FamilyJSON.text($0)) } ?? .null,
                         "quick": .bool(lesson.quick != nil), "plan": JSONValue.from(plan) ?? .null])
            })
            for attempt in lesson.attempts {
                records.append(FamilyRecord(type: "attempt", id: Self.text(attempt.id), child: child, lesson: id, stamp: "1", fromChild: true) {
                    let whole = lesson.complete(attempt)
                    return .object([
                        "lessonId": .string(id), "childId": .string(child), "part": .string(attempt.kind.rawValue),
                        "practisedAt": .string(FamilyJSON.text(attempt.date)), "day": .string(FamilyJSON.day(attempt.date)),
                        "seconds": .number(min(86400, max(0, attempt.seconds))), "score": Self.unit(whole.score),
                        "passed": .bool(whole.score >= lesson.minimum - 0.0001),
                        "right": .number(Double(attempt.count(.right))), "total": .number(Double(attempt.items.count)),
                        // Only what was missed is told apart from the score: the letters or words to practise.
                        "missed": .array(attempt.items.filter { $0.result != .right }.map { .string($0.mark) }),
                        "result": JSONValue.from(attempt) ?? .null,
                    ])
                })
            }
        }

        let quran = QuranLessonStore.shared
        // The questions of a quiz stay with it on the device it was taken on: quizzes are not shared yet.
        for lesson in quran.lessons where lesson.quiz == nil && lesson.childID.map(known.contains) ?? false {
            let child = Self.text(lesson.childID!), id = Self.text(lesson.id)
            var plan = lesson
            plan.attempts = []
            records.append(FamilyRecord(type: "lesson", id: id, child: child, lesson: nil, stamp: familyStamp(plan), fromChild: false) {
                .object(["childId": .string(child), "kind": .string(lesson.practice.rawValue), "due": lesson.due.map { .string(FamilyJSON.text($0)) } ?? .null,
                         "quick": .bool(false), "plan": JSONValue.from(plan) ?? .null])
            })
            for attempt in lesson.attempts {
                records.append(FamilyRecord(type: "attempt", id: Self.text(attempt.id), child: child, lesson: id, stamp: "1", fromChild: true) {
                    let whole = lesson.complete(attempt)
                    let words = attempt.ayat.reduce(0) { $0 + $1.levels.count }, right = attempt.ayat.reduce(0) { $0 + $1.correct }
                    return .object([
                        "lessonId": .string(id), "childId": .string(child), "part": .string(attempt.kind.rawValue),
                        "practisedAt": .string(FamilyJSON.text(attempt.date)), "day": .string(FamilyJSON.day(attempt.date)),
                        "seconds": .number(min(86400, max(0, attempt.seconds))), "score": Self.unit(whole.score),
                        "passed": .bool(whole.score >= lesson.minimum - 0.0001),
                        "right": .number(Double(right)), "total": .number(Double(words)),
                        "missed": .array(attempt.ayat.filter { !$0.isRight }.map { .string("\(lesson.surah):\($0.ayah)") }),
                        "result": JSONValue.from(attempt) ?? .null,
                    ])
                })
            }
        }

        for child in children {
            let id = Self.text(child.id)
            if qaida.hasTrack(of: child.id) {
                let track = qaida.track(of: child.id)
                // A child's device says which page is open; the rest of the track is the parent's.
                records.append(FamilyRecord(type: "track", id: "\(id):qaida", child: id, lesson: nil, stamp: familyStamp(track), fromChild: true) {
                    .object(["childId": .string(id), "kind": .string("qaida"), "track": JSONValue.from(track) ?? .null])
                })
            }
            for practice in [QuranPractice.nazra, .hifz] where quran.hasTrack(practice, of: child.id) {
                let track = quran.track(practice, of: child.id)
                records.append(FamilyRecord(type: "track", id: "\(id):\(practice.rawValue)", child: id, lesson: nil, stamp: familyStamp(track), fromChild: false) {
                    .object(["childId": .string(id), "kind": .string(practice.rawValue), "track": JSONValue.from(track) ?? .null])
                })
            }
        }

        for comment in FamilyComments.shared.all where known.contains(comment.child) {
            let child = Self.text(comment.child)
            records.append(FamilyRecord(type: "comment", id: Self.text(comment.id), child: child, lesson: nil, stamp: familyStamp(comment.body), fromChild: false) {
                .object(["attemptId": .string(Self.text(comment.attempt)), "childId": .string(child), "body": .string(comment.body)])
            })
        }
        return records
    }

    // MARK: Writing

    func apply(_ changes: [FamilyChange]) {
        var children: [Child] = [], goneChildren: Set<UUID> = []
        var qaidaLessons: [QaidaLessonPlan] = [], quranLessons: [QuranLessonPlan] = [], goneLessons: Set<UUID> = []
        var qaidaAttempts: [(lesson: UUID, attempt: QaidaAttempt)] = [], quranAttempts: [(lesson: UUID, attempt: QuranAttempt)] = [], goneAttempts: Set<UUID> = []
        var qaidaTracks: [UUID: QaidaTrack] = [:], quranTracks: [(practice: QuranPractice, child: UUID, track: QuranTrack)] = []
        var comments: [FamilyComment] = [], goneComments: Set<UUID> = []

        for change in changes {
            let data = change.data
            if change.type == "track" {
                // A track's id is its child and its kind of practice.
                let parts = change.id.split(separator: ":").map(String.init)
                guard change.deleted != true, parts.count == 2, let child = UUID(uuidString: parts[0]), let track = data?["track"] else { continue }
                if parts[1] == "qaida" {
                    // A child's device sends only the page that is open; the rest stays as it is here.
                    var whole = JSONValue.from(QaidaLessonStore.shared.track(of: child))?.object ?? [:]
                    whole.merge(track.object ?? [:]) { _, new in new }
                    if let track: QaidaTrack = JSONValue.object(whole).decoded() { qaidaTracks[child] = track }
                } else if let practice = QuranPractice(rawValue: parts[1]), let track: QuranTrack = track.decoded() {
                    quranTracks.append((practice, child, track))
                }
                continue
            }
            guard let id = UUID(uuidString: change.id) else { continue }
            if change.deleted == true {
                switch change.type {
                case "child": goneChildren.insert(id)
                case "lesson": goneLessons.insert(id)
                case "attempt": goneAttempts.insert(id)
                case "comment": goneComments.insert(id)
                default: break
                }
                continue
            }
            guard let data else { continue }
            let kind = data["kind"]?.string
            switch change.type {
            case "child":
                if let profile: ChildProfile = data.decoded() { children.append(profile.child(id)) }
            case "lesson":
                guard let child = data["childId"]?.string.flatMap(UUID.init), let plan = data["plan"] else { continue }
                if kind == "qaida", var lesson: QaidaLessonPlan = plan.decoded() {
                    (lesson.id, lesson.childID) = (id, child)
                    qaidaLessons.append(lesson)
                } else if var lesson: QuranLessonPlan = plan.decoded() {
                    (lesson.id, lesson.childID) = (id, child)
                    quranLessons.append(lesson)
                }
            case "attempt":
                guard let lesson = data["lessonId"]?.string.flatMap(UUID.init), let result = data["result"] else { continue }
                if kind == "qaida", var attempt: QaidaAttempt = result.decoded() {
                    attempt.id = id
                    qaidaAttempts.append((lesson, attempt))
                } else if var attempt: QuranAttempt = result.decoded() {
                    attempt.id = id
                    quranAttempts.append((lesson, attempt))
                }
            case "comment":
                guard let attempt = data["attemptId"]?.string.flatMap(UUID.init), let child = data["childId"]?.string.flatMap(UUID.init), let body = data["body"]?.string else { continue }
                let date = data["createdAt"]?.string.flatMap(FamilyJSON.date) ?? Date()
                comments.append(FamilyComment(id: id, attempt: attempt, child: child, body: body, date: date))
            default:
                break
            }
        }

        ChildStore.shared.merge(children, removed: goneChildren)
        // The names lessons carry follow the children as they are now.
        let names = Dictionary(ChildStore.shared.all.map { ($0.id, $0.name) }, uniquingKeysWith: { first, _ in first })
        for index in qaidaLessons.indices { qaidaLessons[index].child = qaidaLessons[index].childID.flatMap { names[$0] } ?? qaidaLessons[index].child }
        for index in quranLessons.indices { quranLessons[index].child = quranLessons[index].childID.flatMap { names[$0] } ?? quranLessons[index].child }

        if !qaidaLessons.isEmpty || !goneLessons.isEmpty || !qaidaAttempts.isEmpty || !goneAttempts.isEmpty || !qaidaTracks.isEmpty {
            QaidaLessonStore.shared.merge(lessons: qaidaLessons, removed: goneLessons, attempts: qaidaAttempts, removedAttempts: goneAttempts, tracks: qaidaTracks)
        }
        if !quranLessons.isEmpty || !goneLessons.isEmpty || !quranAttempts.isEmpty || !goneAttempts.isEmpty || !quranTracks.isEmpty {
            QuranLessonStore.shared.merge(lessons: quranLessons, removed: goneLessons, attempts: quranAttempts, removedAttempts: goneAttempts, tracks: quranTracks)
        }
        FamilyComments.shared.merge(comments, removed: goneComments)
        FamilyDevice.changed()
    }

    // MARK: Recordings

    func recordings() -> [FamilyRecordingFile] {
        let known = Set(shared.map(\.id))
        var files: [FamilyRecordingFile] = []
        for lesson in QaidaLessonStore.shared.lessons where lesson.childID.map(known.contains) ?? false {
            for attempt in lesson.attempts {
                for item in attempt.items {
                    // The camera clip of a try goes only with its voice.
                    guard let voice = item.recording else { continue }
                    for name in [voice, item.clip].compactMap({ $0 }) {
                        files.append(FamilyRecordingFile(attempt: Self.text(attempt.id), name: name, url: QaidaLessonStore.folder(for: attempt.id).appendingPathComponent(name), date: attempt.date))
                    }
                }
            }
        }
        for lesson in QuranLessonStore.shared.lessons where lesson.quiz == nil && lesson.childID.map(known.contains) ?? false {
            for attempt in lesson.attempts {
                for ayah in attempt.ayat {
                    guard let name = ayah.recording else { continue }
                    files.append(FamilyRecordingFile(attempt: Self.text(attempt.id), name: name, url: QuranLessonStore.folder(for: attempt.id).appendingPathComponent(name), date: attempt.date))
                }
            }
        }
        return files
    }
}
