import CryptoKit
import Foundation

/// The speech model that checks recitations. Its weights (41 MB) are downloaded once, the first time someone wants to
/// recite; its small description files come with the app (Resources/recite-model). Nothing recited leaves the iPhone.
///
/// For a new model: run recite/export_model_ios.py, upload the weights under a new name, and change `version`,
/// `checksum` and Resources/recite-model together.
@Observable @MainActor
final class ReciteModel {
    static let shared = ReciteModel()
    nonisolated private static let version = "model-v1"
    nonisolated private static let checksum = "b258dac7c63d2524281cd8a7105ae0115b95002c542a54b78ce937aeb1928294"
    nonisolated private static let source = URL(string: "https://audio.mujassir.com/speech-models/recite/\(version).bin")!
    nonisolated private static let root = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("ReciteModel", isDirectory: true)

    /// The model, ready to load, or nil if it has not been downloaded.
    nonisolated static var saved: URL? {
        let model = root.appendingPathComponent("\(version).mlmodelc", isDirectory: true)
        return FileManager.default.fileExists(atPath: model.path) ? model : nil
    }

    private(set) var ready = ReciteModel.saved != nil
    /// 0...1 while downloading.
    private(set) var progress: Double?
    private(set) var error: String?

    /// Keeps going if the screen is left, so it is there next time.
    func download() {
        guard !ready, progress == nil else { return }
        progress = 0
        error = nil
        Task {
            do {
                let weights = try await Download.file(Self.source) { value in
                    if self.progress != nil { self.progress = value }
                }
                try await Task.detached { try Self.install(weights) }.value
                ready = true
            } catch let reason as URLError where reason.code != .badServerResponse {
                error = "The download did not finish. Check your internet connection and try again."
            } catch {
                self.error = "The speech checker could not be downloaded. Please try again later."
            }
            progress = nil
        }
    }

    /// Checks the weights and puts the model together. It only gets its final name when complete.
    nonisolated private static func install(_ weights: URL) throws {
        let fm = FileManager.default
        defer { try? fm.removeItem(at: weights) }
        let found = SHA256.hash(data: try Data(contentsOf: weights, options: .mappedIfSafe)).map { String(format: "%02x", $0) }.joined()
        guard found == checksum, let parts = Bundle.main.url(forResource: "recite-model", withExtension: nil) else {
            throw CocoaError(.fileReadCorruptFile)
        }
        try? fm.removeItem(at: root) // an older model, or one that was not finished
        try Download.makeFolder(root)
        let building = root.appendingPathComponent("building", isDirectory: true)
        try fm.copyItem(at: parts, to: building)
        try fm.createDirectory(at: building.appendingPathComponent("weights"), withIntermediateDirectories: true)
        try fm.moveItem(at: weights, to: building.appendingPathComponent("weights/weight.bin"))
        try fm.moveItem(at: building, to: root.appendingPathComponent("\(version).mlmodelc", isDirectory: true))
    }
}
