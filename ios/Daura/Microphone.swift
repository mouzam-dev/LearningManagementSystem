import Combine
import AVFoundation

/// The microphone, for everything in the app that listens. Used from the main thread.
///
/// Every start uses a new audio engine, made only once the audio session is ready to record. An engine keeps the sound
/// format it first saw, and when that is no longer the microphone's (after playing audio, or connecting headphones),
/// attaching to it crashes the app.
final class Microphone {
    struct Unavailable: LocalizedError {
        var errorDescription: String? { "The microphone could not start. Please try again." }
    }

    private var engine: AVAudioEngine?
    var isRunning: Bool { engine?.isRunning ?? false }

    /// The audio session must be active and able to record. `onSound` is called on an audio
    /// thread, with the sound and when it was heard.
    func start(bufferSize: AVAudioFrameCount, onSound: @escaping (AVAudioPCMBuffer, AVAudioTime) -> Void) throws {
        stop()
        let engine = AVAudioEngine()
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        let hardware = input.inputFormat(forBus: 0)
        guard format.sampleRate > 0, format.channelCount > 0, format.sampleRate == hardware.sampleRate else { throw Unavailable() }
        if #available(iOS 27.0, *) {
            // Reports a problem instead of crashing.
            try input.__installTap(onBus: 0, bufferSize: bufferSize, format: format, error: ()) { buffer, time in onSound(buffer, time) }
        } else {
            input.installTap(onBus: 0, bufferSize: bufferSize, format: format) { buffer, time in onSound(buffer, time) }
        }
        engine.prepare()
        do {
            try engine.start()
        } catch {
            input.removeTap(onBus: 0)
            throw error
        }
        self.engine = engine
    }

    func stop() {
        guard let engine else { return }
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        self.engine = nil
    }
}

/// A phone call, Siri or an unplugged headset stops the microphone. Screens that listen pause when this fires,
/// rather than go on saying they are listening.
enum MicrophoneTrouble {
    static var publisher: AnyPublisher<Void, Never> {
        let center = NotificationCenter.default
        let interrupted = center.publisher(for: AVAudioSession.interruptionNotification)
            .filter { ($0.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt) == AVAudioSession.InterruptionType.began.rawValue }
            .map { _ in () }
        let unplugged = center.publisher(for: AVAudioSession.routeChangeNotification)
            .filter { ($0.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt) == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue }
            .map { _ in () }
        return interrupted.merge(with: unplugged).receive(on: DispatchQueue.main).eraseToAnyPublisher()
    }
}
