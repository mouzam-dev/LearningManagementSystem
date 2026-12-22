import Foundation

// Recorded recitations, and what the iPhone's own engine and model answer to them.
//   clips MODEL.mlmodelc SOUNDS_FOLDER CASES CLIPS_FOLDER OUT_FOLDER        See ../make.sh.
//
// A case: NAME SOUNDS AYAT START KEEP_GOING PART,PART,...   SOUNDS is a file of the sounds folder without .json, AYAT is "all" or
// 2-5, and a PART is a clip (001001), a piece of one in seconds (001001@0.5-2), or silence in seconds (_2).
// For each it writes NAME.pcm (16 kHz, 16-bit), NAME.answers, NAME.heard (what the model said at each step: samples and frames as
// Int32, then the log-probabilities as Float32) and NAME.mel (the sound picture of the first 20 s: width, then the values).

let arguments = CommandLine.arguments
func file(_ index: Int, _ name: String) -> URL { URL(fileURLWithPath: arguments[index]).appendingPathComponent(name) }

func clip(_ part: String) throws -> [Int16] {
    if part.hasPrefix("_") { return Array(repeating: 0, count: Int(Double(part.dropFirst())! * 16000)) }
    let name = part.split(separator: "@")
    let sound = try Data(contentsOf: file(4, name[0] + ".pcm")).withUnsafeBytes { Array($0.bindMemory(to: Int16.self)) }
    guard name.count > 1 else { return sound }
    let ends = name[1].split(separator: "-").map { Int(Double($0)! * 16000) }
    return Array(sound[ends[0]..<min(sound.count, ends[1])])
}

let ear = try Ear(model: URL(fileURLWithPath: arguments[1]))
for line in try String(contentsOfFile: arguments[3], encoding: .utf8).split(separator: "\n") where !line.hasPrefix("#") {
    let parts = line.split(separator: " ").map(String.init), name = parts[0]
    var surah = try SurahSounds(contentsOf: file(2, parts[1] + ".json"))
    if parts[2] != "all" {
        let ends = parts[2].split(separator: "-").map { Int($0)! }
        surah = surah.only(Array(ends[0]...ends[1]))
    }
    let samples = try parts[5].split(separator: ",").flatMap { try clip(String($0)) }
    let sound = samples.map { Float($0) / 32768 }
    var heard = Data()
    Ear.record = { count, h in
        [Int32(count), Int32(h.frames)].withUnsafeBytes { heard.append(contentsOf: $0) }
        h.chances.withUnsafeBytes { heard.append(contentsOf: $0) }
    }
    let lines = try answers(Follower(surah, ear: ear, start: Int(parts[3])!, keepGoing: parts[4] == "true"), sound, piece: 4800)
    Ear.record = nil
    let (picture, width) = Ear.mel([Float](repeating: 0, count: 6400) + sound.prefix(320_000) + [Float](repeating: 0, count: 6400))
    var mel = [Int32(width)].withUnsafeBytes { Data($0) }
    picture.withUnsafeBytes { mel.append(contentsOf: $0) }
    try samples.withUnsafeBytes { Data($0) }.write(to: file(5, name + ".pcm"))
    try heard.write(to: file(5, name + ".heard"))
    try mel.write(to: file(5, name + ".mel"))
    try lines.joined(separator: "\n").write(to: file(5, name + ".answers"), atomically: true, encoding: .utf8)
    print(name, lines.count, lines.last!.prefix(60))
}
