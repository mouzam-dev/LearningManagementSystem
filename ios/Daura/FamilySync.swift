import Foundation
import Observation

// Sharing lessons and results between a parent's device and the children's (issue #15). Everything is saved on the
// device first, as it always was; this sends what changed when the device is online and fetches what changed
// elsewhere. Sending something twice never makes two of it: every record has an id made on the device.

/// One record on this device that the family shares.
struct FamilyRecord {
    /// child, lesson, attempt, track or comment.
    var type: String
    var id: String
    /// The child it is about, and for an attempt its lesson: when those go, it goes with them.
    var child: String
    var lesson: String?
    /// Different whenever the record is.
    var stamp: String
    /// Whether a child's device may send it: results, the practice the child chose, and the page that is open.
    var fromChild: Bool
    /// What is sent. Made only when it is.
    var data: () -> JSONValue?

    var key: String { "\(type):\(id)" }
}

/// A recording that belongs to a shared attempt.
struct FamilyRecordingFile {
    var attempt: String
    var name: String
    var url: URL
    /// When it was practised.
    var date: Date
    var isVideo: Bool { name.hasSuffix(".mp4") }
    /// Its name on the service: a voice goes as AAC.
    var sentName: String { name.hasSuffix(".wav") ? name.dropLast(4) + ".m4a" : name }
}

/// The app's own stores, as the sync sees them.
@MainActor
protocol FamilyLocal: AnyObject {
    func records() -> [FamilyRecord]
    /// Takes in what changed elsewhere. Children come before their lessons, lessons before their attempts.
    func apply(_ changes: [FamilyChange])
    /// The recordings of shared attempts, here or not.
    func recordings() -> [FamilyRecordingFile]
}

@MainActor @Observable
final class FamilySync {
    static let shared = FamilySync()

    enum Status: Equatable {
        case idle
        case syncing
        case failed(String)
    }

    private(set) var status = Status.idle
    private(set) var lastSynced: Date?
    /// Recordings are on their way. Lessons and results are already here.
    private(set) var transferring = false
    /// How many changes wait to be sent.
    private(set) var waiting = 0

    @ObservationIgnored var local: FamilyLocal?

    /// What the service is known to have, so that only changes are sent.
    private struct Known: Codable, Equatable {
        var stamp: String
        var child: String
        var lesson: String?
    }

    private struct State: Codable {
        /// How far into the service's change log this device has read.
        var cursor = 0
        /// Whether everything on the service was fetched once.
        var started = false
        var known: [String: Known] = [:]
        /// When each unsent change was made, so that the later change wins even if it is sent late.
        var changed: [String: Date] = [:]
        /// Changes the service would not take as they are. Not sent again until they change.
        var refused: [String: String] = [:]
        var uploaded: Set<String> = []
        var fetched: Set<String> = []
    }

    @ObservationIgnored private var state = State()
    @ObservationIgnored private var running = false
    @ObservationIgnored private var again = false
    @ObservationIgnored private var applying = false
    @ObservationIgnored private var timer: Task<Void, Never>?
    @ObservationIgnored private var transfers: Task<Void, Never>?
    @ObservationIgnored private var transferAgain = false

    private static let order = ["child", "lesson", "attempt", "track", "comment"]
    private static let batch = 50

    private static var file: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Family", isDirectory: true).appendingPathComponent("sync.json")
    }

    private init() {
        if let data = try? Data(contentsOf: Self.file), let saved = try? FamilyJSON.decoder.decode(State.self, from: data) { state = saved }
    }

    private func save() {
        do {
            try FileManager.default.createDirectory(at: Self.file.deletingLastPathComponent(), withIntermediateDirectories: true)
            try FamilyJSON.encoder.encode(state).write(to: Self.file, options: .atomic)
        } catch {
            // Kept in memory; the next sync saves again.
        }
    }

    /// Forgets what the service has, when the parent signs out or the device is disconnected. Nothing on the device
    /// is deleted.
    func reset() {
        timer?.cancel()
        transfers?.cancel()
        transfers = nil
        transferAgain = false
        transferring = false
        state = State()
        try? FileManager.default.removeItem(at: Self.file)
        status = .idle
        lastSynced = nil
        waiting = 0
    }

    /// Something was saved on this device. Sends it shortly, so that a run of changes goes together.
    func changed() {
        guard !applying, FamilySession.shared.role != .none else { return }
        timer?.cancel()
        timer = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            guard !Task.isCancelled else { return }
            await self?.sync()
        }
    }

    // MARK: What to send

    private struct Pending {
        var change: FamilyChange
        var key: String
        var stamp: String?
    }

    /// The differences between this device and what the service is known to have.
    private func pending(_ records: [FamilyRecord], role: FamilyRole) -> [Pending] {
        let now = Date(), isChild = role != .parent
        var here: [String: FamilyRecord] = [:]
        for record in records { here[record.key] = record }
        var result: [Pending] = []

        for record in records where state.known[record.key]?.stamp != record.stamp {
            // A child's device sends results, not plans. What it may not send is the parent's to change.
            guard !isChild || record.fromChild, state.refused[record.key] != record.stamp else { continue }
            let at = state.changed[record.key] ?? now
            state.changed[record.key] = at
            result.append(Pending(change: FamilyChange(type: record.type, id: record.id, changedAt: FamilyJSON.text(at), deleted: nil, data: record.data()), key: record.key, stamp: record.stamp))
        }

        var gone = state.known.filter { here[$0.key] == nil }
        if isChild {
            // Only a parent deletes.
            for key in gone.keys { state.known[key] = nil }
            gone = [:]
        }
        // What goes with its child or its lesson is not sent separately.
        let goneChildren = Set(gone.keys.filter { $0.hasPrefix("child:") }.map { String($0.dropFirst(6)) })
        let goneLessons = Set(gone.keys.filter { $0.hasPrefix("lesson:") }.map { String($0.dropFirst(7)) })
        for (key, known) in gone {
            let parts = key.split(separator: ":", maxSplits: 1).map(String.init)
            guard parts.count == 2 else { continue }
            if parts[0] != "child", goneChildren.contains(known.child) { continue }
            if let lesson = known.lesson, goneLessons.contains(lesson) { continue }
            if parts[0] == "track" { state.known[key] = nil; continue } // a track goes with its child
            let at = state.changed[key] ?? now
            state.changed[key] = at
            result.append(Pending(change: FamilyChange(type: parts[0], id: parts[1], changedAt: FamilyJSON.text(at), deleted: true, data: nil), key: key, stamp: nil))
        }
        return result.sorted { (Self.order.firstIndex(of: $0.change.type) ?? 9, $0.key) < (Self.order.firstIndex(of: $1.change.type) ?? 9, $1.key) }
    }

    /// Whether this device seems to have lost its data, rather than a parent having deleted so much at once.
    /// Then nothing is deleted on the service; the device fetches everything again instead.
    private func looksLost(_ pending: [Pending]) -> Bool {
        func deleted(_ type: String) -> Int { pending.count { $0.change.deleted == true && $0.change.type == type } }
        func known(_ type: String) -> Int { state.known.keys.count { $0.hasPrefix("\(type):") } }
        let children = deleted("child"), lessons = deleted("lesson")
        return (children >= 2 && children == known("child")) || (lessons > 10 && lessons * 2 > known("lesson"))
    }

    // MARK: Sync

    /// Sends what changed here and fetches what changed elsewhere. Returns whether it reached the service.
    /// The recordings follow on their own, since there can be many: nobody waits for them on a screen.
    @discardableResult
    func sync() async -> Bool {
        let session = FamilySession.shared
        guard session.role != .none, let local, FamilyAPI.isSetUp else { return false }
        // A parent's data is kept on the service only once they have agreed to it.
        if session.role == .parent, session.needsConsent { return false }
        if running {
            again = true
            return false
        }
        running = true
        status = .syncing
        defer {
            running = false
            if again {
                again = false
                changed()
            }
        }

        do {
            try await exchange(local, session: session)
            save()
            status = .idle
            lastSynced = Date()
            startTransfers(local, session: session)
            return true
        } catch let error as FamilyError {
            save()
            if error.isSignedOut {
                session.keyRefused(error)
                status = .idle
            } else if error.code == "consent_required" {
                await session.refresh()
                status = .idle
            } else {
                status = .failed(error.errorDescription ?? "Could not sync.")
            }
            return false
        } catch {
            save()
            status = .failed("Could not sync.")
            return false
        }
    }

    private func exchange(_ local: FamilyLocal, session: FamilySession) async throws {
        let api = session.api, role = session.role

        // The first time, everything on the service is fetched before anything is sent, so that a device signing in
        // again meets what it already has rather than sending it all back.
        if !state.started {
            var more = true
            while more {
                let response: FamilySyncResponse = try await api.send("POST", "v1/sync", body: FamilySyncRequest(cursor: state.cursor, full: true, changes: []))
                take(response, local: local, session: session)
                more = response.more
            }
            state.started = true
            save()
        }

        var rounds = 0
        while rounds < 200 {
            rounds += 1
            var waitingNow = pending(local.records(), role: role)
            if looksLost(waitingNow) {
                state = State()
                save()
                try await exchange(local, session: session)
                return
            }
            waiting = waitingNow.count
            let full = waitingNow.count > Self.batch
            waitingNow = Array(waitingNow.prefix(Self.batch))

            let response: FamilySyncResponse = try await api.send("POST", "v1/sync", body: FamilySyncRequest(cursor: state.cursor, changes: waitingNow.map(\.change)))
            let rejected = Dictionary(response.rejected.map { ("\($0.type):\($0.id.lowercased())", $0.reason) }, uniquingKeysWith: { first, _ in first })
            for sent in waitingNow {
                let reason = rejected[sent.key]
                if reason == "invalid" || reason == "gone" {
                    // The service cannot take it as it is. It waits until it changes; nothing is lost here.
                    state.refused[sent.key] = sent.stamp ?? "deleted"
                    continue
                }
                state.changed[sent.key] = nil
                state.refused[sent.key] = nil
                if let stamp = sent.stamp {
                    let record = sent.change
                    state.known[sent.key] = Known(stamp: stamp, child: record.data?["childId"]?.string?.lowercased() ?? (record.type == "child" ? record.id : ""),
                                                  lesson: record.data?["lessonId"]?.string?.lowercased())
                } else {
                    forget(sent.key)
                }
            }
            take(response, local: local, session: session)
            waiting = max(0, waiting - waitingNow.count)
            save()
            if !full && !response.more { break }
        }
    }

    /// Forgets a record that is gone, with what went with it.
    private func forget(_ key: String) {
        state.known[key] = nil
        state.changed[key] = nil
        if key.hasPrefix("child:") {
            let child = String(key.dropFirst(6))
            for (other, known) in state.known where known.child == child { state.known[other] = nil }
        } else if key.hasPrefix("lesson:") {
            let lesson = String(key.dropFirst(7))
            for (other, known) in state.known where known.lesson == lesson { state.known[other] = nil }
        }
    }

    /// Takes in a page of changes from the service.
    private func take(_ response: FamilySyncResponse, local: FamilyLocal, session: FamilySession) {
        session.heard(recordings: response.family.recordings, videos: response.family.videos ?? false)
        state.cursor = max(state.cursor, response.cursor)
        guard !response.changes.isEmpty else { return }
        applying = true
        local.apply(response.changes)
        applying = false
        // What is here now is what the service has, for these records.
        var here: [String: FamilyRecord] = [:]
        for record in local.records() { here[record.key] = record }
        for change in response.changes {
            let key = "\(change.type):\(change.id.lowercased())"
            if change.deleted == true {
                forget(key)
            } else if let record = here[key] {
                state.known[key] = Known(stamp: record.stamp, child: record.child, lesson: record.lesson)
                state.changed[key] = nil
                state.refused[key] = nil
            }
        }
    }

    // MARK: Recordings

    /// The service keeps videos this long.
    private static let videoLife: TimeInterval = 30 * 24 * 3600

    /// Starts on the recordings, or has the round that is under way followed by another.
    private func startTransfers(_ local: FamilyLocal, session: FamilySession) {
        guard session.recordingsOn else { return }
        guard transfers == nil else {
            transferAgain = true
            return
        }
        transferring = true
        transfers = Task {
            repeat {
                transferAgain = false
                try? await transferRecordings(local, session: session)
                // Stopped by `reset`, which has cleared everything for whoever comes next.
                guard !Task.isCancelled else { return }
                save()
            } while transferAgain
            transfers = nil
            transferring = false
        }
    }

    /// Until the recordings are done: iOS lets the app sleep again after a quiet notification.
    func finishTransfers() async { await transfers?.value }

    /// Sends the child's recordings when a parent has turned that on, and fetches the ones made on other devices.
    /// The voices go first; videos have their own switch and wait for Wi-Fi.
    private func transferRecordings(_ local: FamilyLocal, session: FamilySession) async throws {
        guard session.recordingsOn else { return }
        let files = local.recordings()
        try await transfer(files.filter { !$0.isVideo }, session: session)
        save()
        guard session.videosOn, await FamilyNetwork.shared.isFree() else { return }
        try await transfer(files.filter { $0.isVideo && $0.date.timeIntervalSinceNow > -Self.videoLife }, session: session, videos: true)
    }

    private func transfer(_ files: [FamilyRecordingFile], session: FamilySession, videos: Bool = false) async throws {
        let api = session.api
        var wanted: [String: [FamilyRecordingFile]] = [:]

        for file in files {
            let id = "\(file.attempt)/\(file.name)"
            if FileManager.default.fileExists(atPath: file.url.path) {
                guard !state.uploaded.contains(id), state.known["attempt:\(file.attempt)"] != nil,
                      let data = videos ? await FamilyClip.small(file.url) : await FamilyClip.smallVoice(file.url) else { continue }
                do {
                    try await api.upload("v1/recordings/\(file.attempt)/\(file.sentName)", file: data, type: videos ? "video/mp4" : "audio/mp4", free: videos)
                    try Task.checkCancellation()
                    state.uploaded.insert(id)
                } catch let error as FamilyError where error.code == "recordings_off" || error.code == "videos_off" {
                    return
                } catch FamilyError.server {
                    continue // this one cannot be taken; the others may
                }
            } else if !state.fetched.contains(videos ? "\(file.attempt)/video" : file.attempt) {
                wanted[file.attempt, default: []].append(file)
            }
        }

        // A few attempts at a time, the latest first, so that a long history does not hold up a sync.
        for (attempt, missing) in wanted.sorted(by: { $0.value[0].date > $1.value[0].date }).prefix(12) {
            let listed: FamilyRecordingList = try await api.get("v1/recordings/\(attempt)")
            try Task.checkCancellation()
            let offered = Set(listed.recordings.map(\.name))
            // Recordings sent before they were made small are there under their own names.
            for file in missing {
                guard let name = [file.sentName, file.name].first(where: offered.contains) else { continue }
                let data = try await api.download("v1/recordings/\(attempt)/\(name)", free: videos)
                try Task.checkCancellation()
                try? FileManager.default.createDirectory(at: file.url.deletingLastPathComponent(), withIntermediateDirectories: true)
                if name == file.name {
                    try? data.write(to: file.url, options: .atomic)
                } else {
                    guard await FamilyClip.keepVoice(data, at: file.url) else { continue }
                }
                try Task.checkCancellation()
                state.uploaded.insert("\(attempt)/\(file.name)")
            }
            // Some still missing may only mean the child's device is not done sending: asked again for two days.
            let whole = missing.allSatisfy { offered.contains($0.sentName) || offered.contains($0.name) }
            if whole || (!offered.isEmpty && missing[0].date.timeIntervalSinceNow < -2 * 24 * 3600) {
                state.fetched.insert(videos ? "\(attempt)/video" : attempt)
            }
        }
    }
}

/// A short text that changes whenever the data does: FNV-1a over the record's JSON.
func familyStamp<T: Encodable>(_ value: T) -> String {
    guard let data = try? FamilyJSON.encoder.encode(value) else { return "" }
    var hash: UInt64 = 0xcbf2_9ce4_8422_2325
    for byte in data {
        hash ^= UInt64(byte)
        hash = hash &* 0x0000_0100_0000_01b3
    }
    return String(hash, radix: 16)
}
