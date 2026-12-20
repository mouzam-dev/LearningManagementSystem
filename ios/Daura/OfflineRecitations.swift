import SwiftUI

// Recitations kept on the iPhone for listening offline. Each surah is saved as its audio file
// plus the word timings that drive the highlight, under Application Support (not backed up to iCloud).
// Playback in the mushaf uses a saved surah when there is one and streams otherwise.

@Observable @MainActor
final class RecitationStore {
    static let shared = RecitationStore()

    /// Saved surahs for each reciter.
    private(set) var saved: [Int: Set<Int>] = [:]
    /// Download progress (0...1) for each surah being downloaded, keyed by reciter then surah.
    private(set) var progress: [Int: [Int: Double]] = [:]
    /// Surahs waiting to download for each reciter, in order.
    private(set) var queued: [Int: [Int]] = [:]
    /// Size in bytes of each surah's audio, from Quran.com, keyed by reciter then surah.
    private(set) var sizes: [Int: [Int: Int]] = [:]
    var error: String?

    @ObservationIgnored private var workers: [Int: Task<Void, Never>] = [:]
    @ObservationIgnored private var tasks: [Int: URLSessionDownloadTask] = [:]

    private init() { scan() }

    // MARK: Files

    private var root: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appendingPathComponent("Recitations", isDirectory: true)
    }

    private func folder(_ reciter: Int) -> URL { root.appendingPathComponent("\(reciter)", isDirectory: true) }
    private func audioFile(_ reciter: Int, _ surah: Int) -> URL { folder(reciter).appendingPathComponent("\(surah).mp3") }
    private func timingFile(_ reciter: Int, _ surah: Int) -> URL { folder(reciter).appendingPathComponent("\(surah).json") }

    func localAudio(_ reciter: Int, _ surah: Int) -> URL? {
        saved[reciter]?.contains(surah) == true ? audioFile(reciter, surah) : nil
    }

    func localTimings(_ reciter: Int, _ surah: Int) -> Data? {
        guard saved[reciter]?.contains(surah) == true else { return nil }
        return try? Data(contentsOf: timingFile(reciter, surah))
    }

    func isSaved(_ reciter: Int, _ surah: Int) -> Bool { saved[reciter]?.contains(surah) == true }

    private func scan() {
        let fm = FileManager.default
        var found: [Int: Set<Int>] = [:]
        for name in (try? fm.contentsOfDirectory(atPath: root.path)) ?? [] {
            guard let reciter = Int(name) else { continue }
            let files = Set((try? fm.contentsOfDirectory(atPath: folder(reciter).path)) ?? [])
            let surahs = (1...114).filter { files.contains("\($0).mp3") && files.contains("\($0).json") }
            if !surahs.isEmpty { found[reciter] = Set(surahs) }
        }
        saved = found
    }

    /// Bytes on disk for a reciter, or for every reciter when none is given.
    func bytesOnDisk(_ reciter: Int? = nil) -> Int64 {
        let fm = FileManager.default
        let folders = reciter.map { [folder($0)] }
            ?? ((try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: nil)) ?? [])
        var total: Int64 = 0
        for folder in folders {
            for file in (try? fm.contentsOfDirectory(at: folder, includingPropertiesForKeys: [.fileSizeKey])) ?? [] {
                total += Int64((try? file.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
            }
        }
        return total
    }

    // MARK: Sizes

    func loadSizes(_ reciter: Int) async {
        guard sizes[reciter] == nil,
              let url = URL(string: "https://api.qurancdn.com/api/qdc/audio/reciters/\(reciter)/audio_files") else { return }
        struct Response: Decodable {
            let audio_files: [File]
            // Some reciters' lists hold an extra entry with no surah; it is skipped.
            struct File: Decodable { let chapter_id: Int?; let file_size: Double? }
        }
        guard let (data, _) = try? await URLSession.shared.data(from: url),
              let response = try? JSONDecoder().decode(Response.self, from: data) else { return }
        var map: [Int: Int] = [:]
        for file in response.audio_files {
            if let chapter = file.chapter_id { map[chapter] = Int(file.file_size ?? 0) }
        }
        sizes[reciter] = map
    }

    func totalSize(_ reciter: Int) -> Int? {
        guard let map = sizes[reciter] else { return nil }
        let total = (1...114).reduce(0) { $0 + (map[$1] ?? 0) }
        return total > 0 ? total : nil
    }

    // MARK: Downloads

    func isBusy(_ reciter: Int) -> Bool { !(queued[reciter] ?? []).isEmpty || !(progress[reciter] ?? [:]).isEmpty }

    func state(_ reciter: Int, _ surah: Int) -> (queued: Bool, progress: Double?) {
        (queued[reciter]?.contains(surah) == true, progress[reciter]?[surah])
    }

    func download(_ reciter: Int, surahs: [Int]) {
        let wanted = surahs.filter { !isSaved(reciter, $0) && progress[reciter]?[$0] == nil && queued[reciter]?.contains($0) != true }
        guard !wanted.isEmpty else { return }
        queued[reciter, default: []].append(contentsOf: wanted)
        guard workers[reciter] == nil else { return }
        UIApplication.shared.isIdleTimerDisabled = true
        workers[reciter] = Task { await run(reciter) }
    }

    /// Stops a reciter's downloads, or a single waiting or downloading surah.
    func cancel(_ reciter: Int, surah: Int? = nil) {
        if let surah {
            queued[reciter]?.removeAll { $0 == surah }
            if progress[reciter]?[surah] != nil { tasks[reciter]?.cancel() }
            return
        }
        queued[reciter] = []
        tasks[reciter]?.cancel()
    }

    func delete(_ reciter: Int, surah: Int? = nil) {
        if let surah {
            try? FileManager.default.removeItem(at: audioFile(reciter, surah))
            try? FileManager.default.removeItem(at: timingFile(reciter, surah))
            saved[reciter]?.remove(surah)
        } else {
            cancel(reciter)
            try? FileManager.default.removeItem(at: folder(reciter))
            saved[reciter] = nil
        }
    }

    private func run(_ reciter: Int) async {
        while let surah = queued[reciter]?.first {
            queued[reciter]?.removeFirst()
            progress[reciter, default: [:]][surah] = 0
            do {
                try await save(reciter, surah)
                saved[reciter, default: []].insert(surah)
            } catch is CancellationError {
            } catch let error as URLError where error.code == .cancelled {
            } catch {
                self.error = "A surah could not download. Check your connection and try again."
                queued[reciter] = []
            }
            progress[reciter]?[surah] = nil
        }
        workers[reciter] = nil
        if workers.isEmpty { UIApplication.shared.isIdleTimerDisabled = false }
    }

    private func save(_ reciter: Int, _ surah: Int) async throws {
        guard let api = URL(string: "https://api.qurancdn.com/api/qdc/audio/reciters/\(reciter)/audio_files?chapter=\(surah)&segments=true") else {
            throw URLError(.badURL)
        }
        let (timings, _) = try await URLSession.shared.data(from: api)
        struct Head: Decodable {
            let audio_files: [File]
            struct File: Decodable { let audio_url: String }
        }
        guard let raw = try JSONDecoder().decode(Head.self, from: timings).audio_files.first?.audio_url,
              let audioURL = URL(string: raw) else { throw URLError(.badServerResponse) }

        var dir = folder(reciter)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dir.setResourceValues(values)

        let temp = try await downloadFile(audioURL, reciter: reciter, surah: surah)
        let target = audioFile(reciter, surah)
        try? FileManager.default.removeItem(at: target)
        try FileManager.default.moveItem(at: temp, to: target)
        try timings.write(to: timingFile(reciter, surah), options: .atomic)
    }

    private func downloadFile(_ url: URL, reciter: Int, surah: Int) async throws -> URL {
        try await withCheckedThrowingContinuation { continuation in
            var observation: NSKeyValueObservation?
            let task = URLSession.shared.downloadTask(with: url) { location, response, error in
                observation?.invalidate()
                if let error { return continuation.resume(throwing: error) }
                guard let location, (response as? HTTPURLResponse)?.statusCode == 200 else {
                    return continuation.resume(throwing: URLError(.badServerResponse))
                }
                // The system deletes `location` when this handler returns, so move it first.
                let keep = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".mp3")
                do {
                    try FileManager.default.moveItem(at: location, to: keep)
                    continuation.resume(returning: keep)
                } catch {
                    continuation.resume(throwing: error)
                }
            }
            observation = task.progress.observe(\.fractionCompleted) { progress, _ in
                let value = progress.fractionCompleted
                Task { @MainActor in
                    if self.progress[reciter]?[surah] != nil { self.progress[reciter]?[surah] = value }
                }
            }
            tasks[reciter] = task
            task.resume()
        }
    }
}

// MARK: - Settings screens

struct OfflineRecitationsView: View {
    private var store: RecitationStore { .shared }

    var body: some View {
        List {
            Section {
                ForEach(MushafReciter.all) { reciter in
                    NavigationLink { ReciterDownloadsView(reciter: reciter) } label: {
                        HStack(spacing: 14) {
                            ReciterAvatar(reciter: reciter, size: 44)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(reciter.name).font(.body.weight(.medium)).foregroundStyle(Palette.ink).lineLimit(1)
                                Text(summary(reciter)).font(.footnote).foregroundStyle(Palette.muted)
                            }
                            Spacer(minLength: 4)
                            if store.isBusy(reciter.id) {
                                ProgressView()
                            } else if store.saved[reciter.id]?.count == 114 {
                                Image(systemName: "checkmark.circle.fill").foregroundStyle(Palette.green)
                            }
                        }
                    }
                }
            } footer: {
                Text("Downloaded surahs play without a connection in the 15- and 16-line mushaf. Everything else streams. Using \(format(store.bytesOnDisk())) on this iPhone.")
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Offline Recitations")
    }

    private func summary(_ reciter: MushafReciter) -> String {
        let count = store.saved[reciter.id]?.count ?? 0
        if count == 0 { return "\(reciter.style) · Not downloaded" }
        if count == 114 { return "\(reciter.style) · All surahs · \(format(store.bytesOnDisk(reciter.id)))" }
        return "\(reciter.style) · \(count) surahs · \(format(store.bytesOnDisk(reciter.id)))"
    }
}

struct ReciterDownloadsView: View {
    let reciter: MushafReciter
    @State private var chapters: [MushafChapter] = []
    @State private var confirmDeleteAll = false
    private var store: RecitationStore { .shared }

    private var savedCount: Int { store.saved[reciter.id]?.count ?? 0 }

    var body: some View {
        List {
            Section {
                HStack(spacing: 14) {
                    ReciterAvatar(reciter: reciter, size: 64)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(reciter.name).font(.headline).foregroundStyle(Palette.ink)
                        Text(reciter.arabic).font(ArabicFont.geeza.font(size: 16)).foregroundStyle(Palette.green)
                        Text("\(savedCount) of 114 surahs · \(format(store.bytesOnDisk(reciter.id)))")
                            .font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
                .padding(.vertical, 4)
                if store.isBusy(reciter.id) {
                    Button(role: .destructive) { store.cancel(reciter.id) } label: {
                        Label("Stop Downloading", systemImage: "stop.circle")
                    }
                } else if savedCount < 114 {
                    Button { store.download(reciter.id, surahs: Array(1...114)) } label: {
                        Label(savedCount == 0 ? "Download All Surahs" : "Download the Rest", systemImage: "arrow.down.circle")
                    }
                    .badge(store.totalSize(reciter.id).map { format(Int64($0)) } ?? "")
                }
                if savedCount > 0 {
                    Button(role: .destructive) { confirmDeleteAll = true } label: {
                        Label("Remove All Downloads", systemImage: "trash")
                    }
                }
            } footer: {
                Text("Keep the app open while downloading. Downloads stop if the app is closed; tap Download again to continue where they left off.")
            }

            Section("Surahs") {
                ForEach(chapters) { chapter in
                    surahRow(chapter)
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(reciter.style == "Murattal" ? reciter.name : "\(reciter.name) (\(reciter.style))")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if chapters.isEmpty {
                await MushafModel.shared.load(.fifteen)
                chapters = MushafModel.shared.text?.chapters ?? []
            }
            await store.loadSizes(reciter.id)
        }
        .confirmationDialog("Remove all of \(reciter.name)'s downloads?", isPresented: $confirmDeleteAll, titleVisibility: .visible) {
            Button("Remove \(format(store.bytesOnDisk(reciter.id)))", role: .destructive) { store.delete(reciter.id) }
        } message: {
            Text("They will stream again when you play them.")
        }
        .alert("Download failed", isPresented: Binding(get: { store.error != nil }, set: { if !$0 { store.error = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(store.error ?? "")
        }
    }

    private func surahRow(_ chapter: MushafChapter) -> some View {
        let state = store.state(reciter.id, chapter.id)
        let saved = store.isSaved(reciter.id, chapter.id)
        let size = store.sizes[reciter.id]?[chapter.id] ?? 0
        return HStack(spacing: 12) {
            Text("\(chapter.id)")
                .font(.footnote.monospacedDigit())
                .foregroundStyle(Palette.muted)
                .frame(width: 28, alignment: .leading)
            VStack(alignment: .leading, spacing: 2) {
                Text(chapter.name).font(.body).foregroundStyle(Palette.ink)
                if size > 0 { Text(format(Int64(size))).font(.caption).foregroundStyle(Palette.muted) }
            }
            Spacer()
            Text(chapter.arabic).font(.custom(MushafFont.name, size: 19)).foregroundStyle(Palette.green)
            Group {
                if let value = state.progress {
                    Button { store.cancel(reciter.id, surah: chapter.id) } label: {
                        ZStack {
                            Circle().stroke(Palette.green.opacity(0.2), lineWidth: 3)
                            Circle().trim(from: 0, to: value).stroke(Palette.green, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                                .rotationEffect(.degrees(-90))
                            Image(systemName: "stop.fill").font(.system(size: 9)).foregroundStyle(Palette.green)
                        }
                        .frame(width: 26, height: 26)
                    }
                    .accessibilityLabel("Stop downloading \(chapter.name)")
                } else if state.queued {
                    Button { store.cancel(reciter.id, surah: chapter.id) } label: {
                        Image(systemName: "clock").foregroundStyle(Palette.muted)
                    }
                    .accessibilityLabel("Waiting. Tap to cancel")
                } else if saved {
                    Image(systemName: "checkmark.circle.fill").foregroundStyle(Palette.green)
                        .accessibilityLabel("Downloaded")
                } else {
                    Button { store.download(reciter.id, surahs: [chapter.id]) } label: {
                        Image(systemName: "arrow.down.circle").foregroundStyle(Palette.green)
                    }
                    .accessibilityLabel("Download \(chapter.name)")
                }
            }
            .font(.title3)
            .frame(width: 32)
            .buttonStyle(.borderless)
        }
        .swipeActions {
            if saved {
                Button(role: .destructive) { store.delete(reciter.id, surah: chapter.id) } label: {
                    Label("Remove", systemImage: "trash")
                }
            }
        }
    }
}

private func format(_ bytes: Int64) -> String {
    ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
}
