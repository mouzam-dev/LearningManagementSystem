import Foundation

/// The Qaida recitations. Each is downloaded the first time it is played, then kept on the iPhone
/// (Application Support, not backed up to iCloud) so it plays without internet from then on.
@Observable @MainActor
final class QaidaAudio {
    static let shared = QaidaAudio()
    private static let source = URL(string: "https://audio.mujassir.com/qaida")!

    /// How much of each recitation being downloaded has arrived, 0...1.
    private(set) var progress: [String: Double] = [:]
    @ObservationIgnored private var downloads: [String: Task<URL, Error>] = [:]

    private let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("QaidaAudio", isDirectory: true)

    private func file(_ name: String) -> URL { folder.appendingPathComponent("\(name).m4a") }

    /// The saved file, from any thread.
    nonisolated static func savedFile(_ name: String) -> URL? {
        let file = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("QaidaAudio/\(name).m4a")
        return FileManager.default.fileExists(atPath: file.path) ? file : nil
    }

    func saved(_ name: String) -> URL? {
        let file = file(name)
        return FileManager.default.fileExists(atPath: file.path) ? file : nil
    }

    /// The saved file, downloading it first if needed. Asking again while it downloads waits for the same download.
    func fetch(_ name: String) async throws -> URL {
        if let file = saved(name) { return file }
        if let running = downloads[name] { return try await running.value }
        progress[name] = 0
        let task = Task { try await download(name) }
        downloads[name] = task
        defer {
            downloads[name] = nil
            progress[name] = nil
        }
        return try await task.value
    }

    private func download(_ name: String) async throws -> URL {
        let temp = try await Download.file(Self.source.appendingPathComponent("\(name).m4a")) { value in
            if self.progress[name] != nil { self.progress[name] = value }
        }
        // A website may answer with a page of its own, so look at the file itself: MPEG-4 has "ftyp" at byte 4.
        guard let head = try? FileHandle(forReadingFrom: temp).read(upToCount: 8), head.count == 8,
              head.dropFirst(4) == Data("ftyp".utf8) else {
            try? FileManager.default.removeItem(at: temp)
            throw URLError(.badServerResponse)
        }
        try Download.makeFolder(folder)
        try FileManager.default.moveItem(at: temp, to: file(name))
        return file(name)
    }
}
