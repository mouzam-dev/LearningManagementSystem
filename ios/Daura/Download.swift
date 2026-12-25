import Foundation

enum Download {
    /// Downloads a file to a temporary place. `progress` runs from 0 to 1.
    static func file(_ url: URL, inLowDataMode: Bool = true, progress: @escaping @MainActor (Double) -> Void) async throws -> URL {
        var request = URLRequest(url: url)
        request.allowsConstrainedNetworkAccess = inLowDataMode
        return try await withCheckedThrowingContinuation { continuation in
            var observation: NSKeyValueObservation?
            let task = URLSession.shared.downloadTask(with: request) { location, response, error in
                observation?.invalidate()
                if let error { return continuation.resume(throwing: error) }
                guard let location, (response as? HTTPURLResponse)?.statusCode == 200 else {
                    return continuation.resume(throwing: URLError(.badServerResponse))
                }
                // The system deletes `location` when this handler returns, so move it first.
                let keep = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
                continuation.resume(with: Result {
                    try FileManager.default.moveItem(at: location, to: keep)
                    return keep
                })
            }
            observation = task.progress.observe(\.fractionCompleted) { now, _ in
                let value = now.fractionCompleted
                Task { @MainActor in progress(value) }
            }
            task.resume()
        }
    }

    /// Makes a folder in Application Support that iCloud does not back up: everything in it can be downloaded again.
    static func makeFolder(_ folder: URL) throws {
        var folder = folder
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? folder.setResourceValues(values)
    }
}
