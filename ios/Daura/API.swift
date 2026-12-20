import Foundation

enum APIError: LocalizedError {
    case message(String)
    case unauthorized
    var errorDescription: String? {
        switch self {
        case .message(let text): return text
        case .unauthorized: return "This isn’t available right now."
        }
    }
}

enum API {
    static let origin = URL(string: "https://duare-shariye.fly.dev")!
    static let base = URL(string: "https://duare-shariye.fly.dev/api")!
    static let quran = URL(string: "https://api.quran.com/api/v4")!

    static func url(_ path: String, query: [String: String] = [:]) -> URL {
        var parts = URLComponents(url: base.appending(path: path), resolvingAgainstBaseURL: false)!
        if !query.isEmpty {
            parts.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        }
        return parts.url!
    }

    static func quranURL(_ path: String, query: [String: String] = [:]) -> URL {
        var parts = URLComponents(url: quran.appending(path: path), resolvingAgainstBaseURL: false)!
        if !query.isEmpty {
            parts.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) }
        }
        return parts.url!
    }
}

struct APIClient {

    func get<T: Decodable>(_ url: URL, as type: T.Type = T.self) async throws -> T {
        try await send(url, method: "GET", body: nil, as: type)
    }

    func postJSON<Body: Encodable, T: Decodable>(_ url: URL, body: Body, as type: T.Type = T.self) async throws -> T {
        let data = try JSONEncoder().encode(body)
        return try await send(url, method: "POST", body: data, contentType: "application/json", as: type)
    }

    func data(_ url: URL) async throws -> (Data, HTTPURLResponse) {
        let request = URLRequest(url: url)
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw APIError.message("No response.") }
        return (data, http)
    }

    private func send<T: Decodable>(_ url: URL, method: String, body: Data?, contentType: String? = nil, as type: T.Type) async throws -> T {
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpBody = body
        if let contentType { request.setValue(contentType, forHTTPHeaderField: "Content-Type") }
        let (data, response) = try await URLSession.shared.data(for: request)
        try Self.check(response, data: data)
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return try decoder.decode(T.self, from: data)
    }

    private static func check(_ response: URLResponse, data: Data) throws {
        guard let http = response as? HTTPURLResponse else { throw APIError.message("No response.") }
        if http.statusCode == 401 { throw APIError.unauthorized }
        if (200..<300).contains(http.statusCode) { return }
        if let problem = try? JSONDecoder().decode(Problem.self, from: data) {
            let detail = problem.errors?.values.flatMap { $0 }.joined(separator: " ")
            throw APIError.message(detail?.isEmpty == false ? detail! : (problem.title ?? problem.message ?? "Request failed."))
        }
        throw APIError.message("Request failed (\(http.statusCode)).")
    }
}

struct Problem: Decodable {
    var title: String?
    var message: String?
    var errors: [String: [String]]?
}

struct Paged<T: Decodable>: Decodable {
    var items: [T]
}

struct QuranChapterDTO: Decodable, Identifiable, Hashable {
    var id: Int
    var nameSimple: String
    var nameArabic: String
    var versesCount: Int
    var revelationPlace: String
    var translatedName: String

    enum CodingKeys: String, CodingKey {
        case id
        case nameSimple = "name_simple"
        case nameArabic = "name_arabic"
        case versesCount = "verses_count"
        case revelationPlace = "revelation_place"
        case translatedName = "translated_name"
    }

    struct Translated: Decodable { var name: String }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(Int.self, forKey: .id)
        nameSimple = try c.decode(String.self, forKey: .nameSimple)
        nameArabic = try c.decode(String.self, forKey: .nameArabic)
        versesCount = try c.decode(Int.self, forKey: .versesCount)
        revelationPlace = try c.decode(String.self, forKey: .revelationPlace)
        translatedName = (try? c.decode(Translated.self, forKey: .translatedName))?.name ?? ""
    }
}

struct QuranVerse: Identifiable, Hashable {
    var id: String { verseKey }
    var verseNumber: Int
    var verseKey: String
    var arabic: String
    var translation: String
}

struct LibraryResults: Decodable {
    var quran: [QuranHit]
    var quranTotal: Int
}

struct QuranHit: Decodable, Identifiable, Hashable {
    var surah: Int
    var ayah: Int
    var surahName: String
    var surahNameAr: String
    var textAr: String
    var textEn: String
    var textUr: String
    var snippet: String
    var id: String { "\(surah):\(ayah)" }
}

enum QuranAPI {
    static func chapters() async throws -> [QuranChapterDTO] {
        struct Wrap: Decodable { var chapters: [QuranChapterDTO] }
        return try await APIClient().get(API.quranURL("chapters", query: ["language": "en"]), as: Wrap.self).chapters
    }

    static func verses(chapter: Int, translation: Int) async throws -> [QuranVerse] {
        struct Wrap: Decodable { var verses: [Raw] }
        struct Raw: Decodable {
            var verse_number: Int
            var verse_key: String
            var text_uthmani: String?
            var text_indopak: String?
            var translations: [Tr]?
        }
        struct Tr: Decodable { var text: String }
        let url = API.quranURL("verses/by_chapter/\(chapter)", query: [
            "language": "en",
            "fields": "text_uthmani,text_indopak",
            "translations": "\(translation)",
            "per_page": "300",
        ])
        let wrap = try await APIClient().get(url, as: Wrap.self)
        return wrap.verses.map {
            QuranVerse(
                verseNumber: $0.verse_number,
                verseKey: $0.verse_key,
                arabic: $0.text_uthmani ?? $0.text_indopak ?? "",
                translation: stripHTML($0.translations?.first?.text ?? "")
            )
        }
    }

    static func chapterAudio(chapter: Int) async throws -> URL? {
        struct Wrap: Decodable { var audio_file: File? }
        struct File: Decodable { var audio_url: String }
        let wrap = try await APIClient().get(API.quranURL("chapter_recitations/7/\(chapter)"), as: Wrap.self)
        guard let raw = wrap.audio_file?.audio_url, let url = URL(string: raw) else { return nil }
        return url
    }
}
