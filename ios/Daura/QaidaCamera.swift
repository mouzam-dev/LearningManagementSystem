import AVFoundation
import SwiftUI

/// The front camera during a Qaida lesson: a small clip of the child for each try, to show in a corner of the shared
/// video. Picture only: the microphone belongs to the recitation check, and the clip is matched to its sound by time.
final class QaidaCamera: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate, @unchecked Sendable {
    struct Clip: Sendable {
        let url: URL
        /// When its first picture was taken, in seconds of the device's clock (as `AVAudioTime.seconds(forHostTime:)`).
        let start: Double
    }

    /// Clips are square and small: they fill a corner.
    static let side = 480
    private static let rate: Int32 = 15
    private static let folder = FileManager.default.temporaryDirectory.appendingPathComponent("qaida-camera", isDirectory: true)

    let session = AVCaptureSession()
    private(set) var device: AVCaptureDevice?
    private let queue = DispatchQueue(label: "daura.qaida.camera")
    private let output = AVCaptureVideoDataOutput()
    private var rotation: AVCaptureDevice.RotationCoordinator?
    private var configured = false

    // Used on the queue.
    private var wanted = false
    private var writer: AVAssetWriter?
    private var input: AVAssetWriterInput?
    private var first: CMTime?
    private var frames = 0

    static var allowed: Bool { AVCaptureDevice.authorizationStatus(for: .video) == .authorized }
    static var front: AVCaptureDevice? { AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: .front) }

    /// Asks the first time. false without a front camera, or when it is not allowed.
    static func request() async -> Bool {
        guard front != nil else { return false }
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: return true
        case .notDetermined: return await AVCaptureDevice.requestAccess(for: .video)
        default: return false
        }
    }

    /// Turns the camera on. false when it cannot.
    func start() async -> Bool {
        guard Self.allowed else { return false }
        return await withCheckedContinuation { continuation in
            queue.async { [self] in
                if !configured { configured = configure() }
                if configured, !session.isRunning { session.startRunning() }
                continuation.resume(returning: configured && session.isRunning)
            }
        }
    }

    /// Turns the camera off, and drops a clip being made.
    func stop() {
        queue.async { [self] in
            drop()
            if session.isRunning { session.stopRunning() }
        }
    }

    /// Starts a clip, from the next picture.
    func begin() {
        queue.async { [self] in
            drop()
            wanted = true
        }
    }

    /// Ends the clip. nil when nothing was filmed.
    func end() async -> Clip? {
        await withCheckedContinuation { continuation in
            queue.async { [self] in
                wanted = false
                guard let writer, let input, let first, frames > 0 else {
                    drop()
                    continuation.resume(returning: nil)
                    return
                }
                self.writer = nil
                self.input = nil
                self.first = nil
                input.markAsFinished()
                writer.finishWriting {
                    let made = writer.status == .completed
                    if !made { try? FileManager.default.removeItem(at: writer.outputURL) }
                    continuation.resume(returning: made ? Clip(url: writer.outputURL, start: first.seconds) : nil)
                }
            }
        }
    }

    private func drop() {
        wanted = false
        if let writer {
            writer.cancelWriting()
            try? FileManager.default.removeItem(at: writer.outputURL)
        }
        writer = nil
        input = nil
        first = nil
        frames = 0
    }

    private func configure() -> Bool {
        guard let camera = Self.front, let source = try? AVCaptureDeviceInput(device: camera) else { return false }
        try? FileManager.default.removeItem(at: Self.folder)
        try? FileManager.default.createDirectory(at: Self.folder, withIntermediateDirectories: true)
        session.beginConfiguration()
        defer { session.commitConfiguration() }
        // The audio session is the recitation check's: the camera must leave it alone.
        session.automaticallyConfiguresApplicationAudioSession = false
        if session.canSetSessionPreset(.vga640x480) { session.sessionPreset = .vga640x480 }
        guard session.canAddInput(source), session.canAddOutput(output) else { return false }
        session.addInput(source)
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: queue)
        session.addOutput(output)
        if (try? camera.lockForConfiguration()) != nil {
            let length = CMTime(value: 1, timescale: Self.rate)
            let fits = camera.activeFormat.videoSupportedFrameRateRanges.contains { $0.minFrameRate <= Double(Self.rate) && $0.maxFrameRate >= Double(Self.rate) }
            if fits {
                camera.activeVideoMinFrameDuration = length
                camera.activeVideoMaxFrameDuration = length
            }
            camera.unlockForConfiguration()
        }
        device = camera
        rotation = AVCaptureDevice.RotationCoordinator(device: camera, previewLayer: nil)
        if let connection = output.connection(with: .video) {
            // As in a mirror, which is how the child sees the preview.
            if connection.isVideoMirroringSupported {
                connection.automaticallyAdjustsVideoMirroring = false
                connection.isVideoMirrored = true
            }
        }
        turn()
        return true
    }

    /// Keeps the picture upright however the device is held.
    private func turn() {
        guard let connection = output.connection(with: .video), let angle = rotation?.videoRotationAngleForHorizonLevelCapture,
              connection.videoRotationAngle != angle, connection.isVideoRotationAngleSupported(angle) else { return }
        connection.videoRotationAngle = angle
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput buffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard wanted else { return }
        let time = CMSampleBufferGetPresentationTimeStamp(buffer)
        if writer == nil {
            turn()
            let url = Self.folder.appendingPathComponent(UUID().uuidString + ".mp4")
            guard let made = try? AVAssetWriter(outputURL: url, fileType: .mp4) else { return }
            let picture = AVAssetWriterInput(mediaType: .video, outputSettings: [
                AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: Self.side, AVVideoHeightKey: Self.side,
                AVVideoScalingModeKey: AVVideoScalingModeResizeAspectFill,
                AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 500_000, AVVideoMaxKeyFrameIntervalDurationKey: 1]
            ])
            picture.expectsMediaDataInRealTime = true
            guard made.canAdd(picture) else { return }
            made.add(picture)
            guard made.startWriting() else { return }
            made.startSession(atSourceTime: time)
            writer = made
            input = picture
            first = time
            frames = 0
        }
        guard let input, input.isReadyForMoreMediaData, input.append(buffer) else { return }
        frames += 1
    }
}

/// What the camera sees, for the corner of the lesson screen.
struct QaidaCameraPreview: UIViewRepresentable {
    let camera: QaidaCamera

    func makeUIView(context: Context) -> Lens {
        let view = Lens()
        view.camera = camera
        view.layer.session = camera.session
        view.layer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ view: Lens, context: Context) {}

    final class Lens: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        override var layer: AVCaptureVideoPreviewLayer { super.layer as! AVCaptureVideoPreviewLayer }
        var camera: QaidaCamera?
        private var rotation: AVCaptureDevice.RotationCoordinator?

        override func layoutSubviews() {
            super.layoutSubviews()
            guard let connection = layer.connection, let device = camera?.device else { return }
            if rotation == nil { rotation = AVCaptureDevice.RotationCoordinator(device: device, previewLayer: layer) }
            if let angle = rotation?.videoRotationAngleForHorizonLevelPreview, connection.isVideoRotationAngleSupported(angle) {
                connection.videoRotationAngle = angle
            }
        }
    }
}

/// Reads a clip's pictures in order, for drawing into the shared video.
final class QaidaClipFrames {
    private let reader: AVAssetReader
    private let output: AVAssetReaderTrackOutput
    private var held: (time: Double, image: CGImage)?
    private var next: (time: Double, image: CGImage)?
    private var ended = false

    init?(_ url: URL) async {
        let asset = AVURLAsset(url: url)
        guard let track = try? await asset.loadTracks(withMediaType: .video).first, let reader = try? AVAssetReader(asset: asset) else { return nil }
        output = AVAssetReaderTrackOutput(track: track, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA])
        output.alwaysCopiesSampleData = false
        guard reader.canAdd(output) else { return nil }
        reader.add(output)
        guard reader.startReading() else { return nil }
        self.reader = reader
        next = read()
        held = next
    }

    /// The picture showing at a time in the clip. Times must not go back. Before the first picture it is the first,
    /// and after the last one the last.
    func image(at seconds: Double) -> CGImage? {
        while let coming = next, coming.time <= seconds {
            held = coming
            next = read()
        }
        return held?.image
    }

    private func read() -> (time: Double, image: CGImage)? {
        guard !ended else { return nil }
        guard let sample = output.copyNextSampleBuffer(), let buffer = CMSampleBufferGetImageBuffer(sample) else {
            ended = true
            return nil
        }
        CVPixelBufferLockBaseAddress(buffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(buffer, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(buffer) else { return nil }
        let width = CVPixelBufferGetWidth(buffer), height = CVPixelBufferGetHeight(buffer), row = CVPixelBufferGetBytesPerRow(buffer)
        let data = Data(bytes: base, count: row * height) as CFData
        guard let provider = CGDataProvider(data: data),
              let image = CGImage(width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: row,
                                  space: CGColorSpace(name: CGColorSpace.sRGB)!,
                                  bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue),
                                  provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent) else { return nil }
        // Counted from the clip's first picture.
        let time = CMSampleBufferGetPresentationTimeStamp(sample).seconds
        if origin == nil { origin = time }
        return (time - (origin ?? time), image)
    }

    private var origin: Double?
}
