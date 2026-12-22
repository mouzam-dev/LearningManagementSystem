import AVFoundation
import Network

/// Recordings as they are sent to the family: small copies. What is on the device that made them stays as it was.
/// A camera clip is made just big enough for the corner of a shared video and the review screen.
enum FamilyClip {
    /// The corner of the shared video is 236 pixels.
    private static let side = 240
    private static let bits = 70_000

    /// The small copy. Its pictures keep their times, so the voice stays in step. nil when it could not be made.
    nonisolated static func small(_ url: URL) async -> Data? {
        let asset = AVURLAsset(url: url)
        let made = FileManager.default.temporaryDirectory.appendingPathComponent("send-\(UUID().uuidString).mp4")
        defer { try? FileManager.default.removeItem(at: made) }
        guard let track = try? await asset.loadTracks(withMediaType: .video).first,
              let turned = try? await track.load(.preferredTransform),
              let reader = try? AVAssetReader(asset: asset), let writer = try? AVAssetWriter(outputURL: made, fileType: .mp4) else { return nil }
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange])
        output.alwaysCopiesSampleData = false
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.hevc, AVVideoWidthKey: side, AVVideoHeightKey: side,
            AVVideoScalingModeKey: AVVideoScalingModeResizeAspectFill,
            AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: bits, AVVideoMaxKeyFrameIntervalDurationKey: 1]
        ])
        input.expectsMediaDataInRealTime = false
        input.transform = turned
        guard reader.canAdd(output), writer.canAdd(input) else { return nil }
        reader.add(output)
        writer.add(input)
        guard reader.startReading(), writer.startWriting() else { return nil }
        var started = false
        while let picture = output.copyNextSampleBuffer() {
            if !started {
                writer.startSession(atSourceTime: CMSampleBufferGetPresentationTimeStamp(picture))
                started = true
            }
            while !input.isReadyForMoreMediaData {
                guard writer.status == .writing else { return nil }
                try? await Task.sleep(for: .milliseconds(5))
            }
            guard input.append(picture) else { return nil }
        }
        guard started, reader.status == .completed else {
            writer.cancelWriting()
            return nil
        }
        input.markAsFinished()
        await writer.finishWriting()
        guard writer.status == .completed, let copy = try? Data(contentsOf: made) else { return nil }
        // A clip that was small already goes as it is.
        if let whole = try? Data(contentsOf: url), whole.count <= copy.count { return whole }
        return copy
    }

    /// A recording of the voice as AAC, about a sixth of its size. nil when it could not be made.
    nonisolated static func smallVoice(_ url: URL) async -> Data? {
        let made = FileManager.default.temporaryDirectory.appendingPathComponent("send-\(UUID().uuidString).m4a")
        defer { try? FileManager.default.removeItem(at: made) }
        guard let source = try? AVAudioFile(forReading: url), copy(source, to: made, settings: [
            AVFormatIDKey: kAudioFormatMPEG4AAC, AVSampleRateKey: source.fileFormat.sampleRate, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 32_000
        ]) else { return nil }
        return (try? Data(contentsOf: made)).map(withoutFiller)
    }

    /// The system leaves over 20 KB empty in the file (a "free" box between its index and its sound), several times
    /// the size of a short try. Without it, what the index says about where the sound is moves back by as much.
    nonisolated static func withoutFiller(_ file: Data) -> Data {
        var bytes = [UInt8](file)
        func number(_ at: Int) -> Int { bytes[at..<at + 4].reduce(0) { $0 << 8 | Int($1) } }
        func isNamed(_ name: String, _ at: Int) -> Bool { bytes[at..<at + 4].elementsEqual(name.utf8) }
        var at = 0, index: Range<Int>?, filler: Range<Int>?
        while at + 8 <= bytes.count {
            let size = number(at)
            guard size >= 8, at + size <= bytes.count else { return file }
            if isNamed("moov", at + 4) { index = at..<at + size }
            if isNamed("free", at + 4), filler == nil { filler = at..<at + size }
            if isNamed("mdat", at + 4) { break }
            at += size
        }
        // Only the layout that is known: index, filler, sound.
        guard let index, let filler, index.upperBound == filler.lowerBound, filler.upperBound == at,
              let table = (index.lowerBound..<index.upperBound - 12).first(where: { isNamed("stco", $0) }) else { return file }
        let count = number(table + 8)
        guard count > 0, table + 12 + count * 4 <= index.upperBound else { return file }
        for entry in 0..<count {
            let place = table + 12 + entry * 4, moved = number(place) - filler.count
            guard moved > 0 else { return file }
            for byte in 0..<4 { bytes[place + byte] = UInt8(truncatingIfNeeded: moved >> (24 - 8 * byte)) }
        }
        bytes.removeSubrange(filler)
        return Data(bytes)
    }

    /// Puts a voice that came as AAC back as the 16-bit WAV that the rest of the app reads.
    nonisolated static func keepVoice(_ data: Data, at place: URL) async -> Bool {
        let name = UUID().uuidString, folder = FileManager.default.temporaryDirectory
        let came = folder.appendingPathComponent("came-\(name).m4a"), made = folder.appendingPathComponent("came-\(name).wav")
        defer { for file in [came, made] { try? FileManager.default.removeItem(at: file) } }
        guard (try? data.write(to: came)) != nil, let source = try? AVAudioFile(forReading: came), copy(source, to: made, settings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: source.fileFormat.sampleRate, AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false
        ]), let whole = try? Data(contentsOf: made) else { return false }
        return (try? whole.write(to: place, options: .atomic)) != nil
    }

    /// Copies a sound into another format. The new file is finished when this returns.
    nonisolated private static func copy(_ source: AVAudioFile, to place: URL, settings: [String: Any]) -> Bool {
        guard source.length > 0, let made = try? AVAudioFile(forWriting: place, settings: settings, commonFormat: .pcmFormatFloat32, interleaved: false),
              let piece = AVAudioPCMBuffer(pcmFormat: source.processingFormat, frameCapacity: 16_384) else { return false }
        while source.framePosition < source.length {
            guard (try? source.read(into: piece)) != nil, piece.frameLength > 0, (try? made.write(from: piece)) != nil else { return false }
        }
        made.close()
        return true
    }
}

/// Whether the device is on Wi-Fi (or a cable) that is not a phone's hotspot. Videos wait for it.
@MainActor
final class FamilyNetwork {
    static let shared = FamilyNetwork()

    private let monitor = NWPathMonitor()
    /// nil until the system has said what the network is, which takes a moment after the start.
    private var free: Bool?

    private init() {
        monitor.pathUpdateHandler = { path in
            let free = path.status == .satisfied && !path.isExpensive && !path.isConstrained
            Task { @MainActor in FamilyNetwork.shared.heard(free) }
        }
        monitor.start(queue: DispatchQueue(label: "family.network"))
    }

    private func heard(_ now: Bool) {
        let before = free
        free = now
        // Back on Wi-Fi: the clips that waited for it go now.
        if before == false, now, FamilySession.shared.videosOn { Task { await FamilySync.shared.sync() } }
    }

    func isFree() async -> Bool {
        for _ in 0..<20 where free == nil { try? await Task.sleep(for: .milliseconds(100)) }
        return free ?? false
    }
}
