import AVFoundation
import ReciteEngine
import SwiftUI

/// How a Qaida try went, as the student sees it.
enum QaidaVerdict: Equatable {
    /// Heard, without checking (the speech checker is not downloaded, or checking is off).
    case heard
    case right
    case close
    case different

    var symbol: String {
        switch self {
        case .heard: "hand.thumbsup.fill"
        case .right: "checkmark.circle.fill"
        case .close: "hand.thumbsup.fill"
        case .different: "ear.fill"
        }
    }

    var color: Color {
        switch self {
        case .heard, .right: .green
        case .close: Palette.goldDeep
        case .different: .red
        }
    }

    var label: String {
        switch self {
        case .heard: "Heard"
        case .right: "Correct"
        case .close: "Nearly"
        case .different: "Listen again"
        }
    }
}

/// Compares a student's try with the teacher's recording of the same letter, and with the other letters on the page, on
/// the iPhone. Uses the Practice Tilawat speech model, so only once it has been downloaded. Nothing is sent anywhere.
actor QaidaChecker {
    static let shared = QaidaChecker()
    private var ear: Ear?
    private var teachers: [String: Listening] = [:]

    /// nil when it cannot check: no model, or the lesson's recording is not on the phone.
    func judge(_ attempt: [Float], mark: QaidaMark, page: [QaidaMark]) -> Likeness? {
        guard let ear = loadEar(), let expected = teacher(mark, ear: ear) else { return nil }
        guard let tried = try? ear.listen(attempt) else { return nil }
        // The same letter can appear more than once on a page; those are not other letters.
        let others = page.filter { $0.label != mark.label && $0.id != mark.id }.compactMap { teacher($0, ear: ear) }
        return tried.likeness(to: expected, among: others)
    }

    /// Hears the page's recordings ahead of time, so the first check is quick.
    func prepare(_ page: [QaidaMark]) {
        guard let ear = loadEar() else { return }
        for mark in page { _ = teacher(mark, ear: ear) }
    }

    private func loadEar() -> Ear? {
        if let ear { return ear }
        guard let url = ReciteModel.saved, let made = try? Ear(model: url) else { return nil }
        ear = made
        return made
    }

    private func teacher(_ mark: QaidaMark, ear: Ear) -> Listening? {
        if let known = teachers[mark.id] { return known }
        guard mark.end - mark.start < 30,
              let file = QaidaAudio.savedFile(mark.video),
              let audio = Self.read(file, from: mark.start, to: mark.end),
              let heard = try? ear.listen(audio), !heard.isEmpty else { return nil }
        teachers[mark.id] = heard
        return heard
    }

    /// Part of a recording as 16 kHz mono sound.
    private static func read(_ url: URL, from start: Double, to end: Double) -> [Float]? {
        guard let file = try? AVAudioFile(forReading: url) else { return nil }
        let format = file.processingFormat
        let first = AVAudioFramePosition(max(0, start) * format.sampleRate)
        let count = AVAudioFrameCount(max(0, end - start) * format.sampleRate)
        guard first < file.length, count > 0,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: count) else { return nil }
        file.framePosition = first
        guard (try? file.read(into: buffer, frameCount: count)) != nil else { return nil }
        return QaidaSound.resample(buffer)
    }
}

enum QaidaSound {
    static let output = AVAudioFormat(commonFormat: .pcmFormatFloat32, sampleRate: 16000, channels: 1, interleaved: false)!

    /// Any sound as 16 kHz mono, -1...1.
    static func resample(_ buffer: AVAudioPCMBuffer, using converter: AVAudioConverter? = nil) -> [Float]? {
        guard let converter = converter ?? AVAudioConverter(from: buffer.format, to: output) else { return nil }
        let capacity = AVAudioFrameCount(Double(buffer.frameLength) * output.sampleRate / buffer.format.sampleRate) + 64
        guard let converted = AVAudioPCMBuffer(pcmFormat: output, frameCapacity: capacity) else { return nil }
        var error: NSError?
        var given = false
        converter.convert(to: converted, error: &error) { _, status in
            if given {
                status.pointee = .noDataNow
                return nil
            }
            given = true
            status.pointee = .haveData
            return buffer
        }
        guard error == nil, let channel = converted.floatChannelData else { return nil }
        return Array(UnsafeBufferPointer(start: channel[0], count: Int(converted.frameLength)))
    }
}
