import Foundation

enum APIError: LocalizedError {
    case message(String)
    case unauthorized
    var errorDescription: String? {
        switch self {
        case .message(let text): return text
        case .unauthorized: return "Please sign in again."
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
    var token: String?

    func get<T: Decodable>(_ url: URL, as type: T.Type = T.self) async throws -> T {
        try await send(url, method: "GET", body: nil, as: type)
    }

    func postJSON<Body: Encodable, T: Decodable>(_ url: URL, body: Body, as type: T.Type = T.self) async throws -> T {
        let data = try JSONEncoder().encode(body)
        return try await send(url, method: "POST", body: data, contentType: "application/json", as: type)
    }

    func postEmpty<T: Decodable>(_ url: URL, as type: T.Type = T.self) async throws -> T {
        try await send(url, method: "POST", body: nil, as: type)
    }

    func postBytes(_ url: URL, bytes: Data) async throws -> Data {
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = bytes
        request.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
        authorize(&request)
        let (data, response) = try await URLSession.shared.data(for: request)
        try Self.check(response, data: data)
        return data
    }

    func data(_ url: URL) async throws -> (Data, HTTPURLResponse) {
        var request = URLRequest(url: url)
        authorize(&request)
        let (data, response) = try await URLSession.shared.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw APIError.message("No response.") }
        return (data, http)
    }

    private func send<T: Decodable>(_ url: URL, method: String, body: Data?, contentType: String? = nil, as type: T.Type) async throws -> T {
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpBody = body
        if let contentType { request.setValue(contentType, forHTTPHeaderField: "Content-Type") }
        authorize(&request)
        let (data, response) = try await URLSession.shared.data(for: request)
        try Self.check(response, data: data)
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .iso8601
        return try decoder.decode(T.self, from: data)
    }

    /// Adds the sign-in token when there is one, and always this phone's id, so features that work
    /// without an account (the recitation checker) can tell one phone's session from another's.
    private func authorize(_ request: inout URLRequest) {
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        request.setValue(DeviceID.value, forHTTPHeaderField: "X-Device-Id")
    }

    private static func check(_ response: URLResponse, data: Data) throws {
        guard let http = response as? HTTPURLResponse else { throw APIError.message("No response.") }
        if http.statusCode == 401 { throw APIError.unauthorized }
        if (200..<300).contains(http.statusCode) { return }
        if let problem = try? JSONDecoder().decode(Problem.self, from: data) {
            let detail = problem.errors?.values.flatMap { $0 }.joined(separator: " ")
            throw APIError.message(detail?.isEmpty == false ? detail! : (problem.title ?? problem.message ?? "Request failed."))
        }
        if let auth = try? JSONDecoder().decode(AuthResponse.self, from: data), !auth.message.isEmpty {
            throw APIError.message(auth.message)
        }
        throw APIError.message("Request failed (\(http.statusCode)).")
    }
}

/// A random id made once per install, kept in UserDefaults. It names no person.
enum DeviceID {
    static let value: String = {
        let key = "device.id"
        if let saved = UserDefaults.standard.string(forKey: key) { return saved }
        let made = UUID().uuidString
        UserDefaults.standard.set(made, forKey: key)
        return made
    }()
}

struct Problem: Decodable {
    var title: String?
    var message: String?
    var errors: [String: [String]]?
}

struct Paged<T: Decodable>: Decodable {
    var items: [T]
}

struct AuthUser: Codable, Hashable {
    var id: UUID
    var email: String
    var firstName: String
    var lastName: String
    var role: String
    var isVerified: Bool
}

struct AuthResponse: Decodable {
    var success: Bool
    var message: String
    var accessToken: String?
    var refreshToken: String?
    var user: AuthUser?
}

struct LoginBody: Encodable {
    var email: String
    var password: String
}

struct RegisterBody: Encodable {
    var firstName: String
    var lastName: String
    var email: String
    var password: String
    var role: String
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

struct SunnahCollection: Decodable, Identifiable, Hashable {
    var name: String
    var titleEn: String
    var titleAr: String
    var hasBooks: Bool
    var totalHadith: Int
    var id: String { name }
}

struct SunnahBook: Decodable, Identifiable, Hashable {
    var bookNumber: String
    var nameEn: String
    var nameAr: String
    var numberOfHadith: Int
    var id: String { bookNumber }
}

struct SunnahHadith: Decodable, Identifiable, Hashable {
    var collection: String
    var bookNumber: String
    var hadithNumber: String
    var chapterEn: String?
    var bodyEn: String
    var bodyAr: String
    var grade: String?
    var id: String { collection + "-" + hadithNumber }
}

struct SunnahPage<T: Decodable>: Decodable {
    var data: [T]
    var total: Int
    var next: Int?
}

struct LibraryResults: Decodable {
    var quran: [QuranHit]
    var hadith: [HadithHit]
    var quranTotal: Int
    var hadithTotal: Int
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

struct HadithHit: Decodable, Identifiable, Hashable {
    var id: Int
    var collection: String
    var collectionTitle: String
    var hadithNumber: String
    var grade: String?
    var textEn: String
    var textAr: String
    var snippet: String
}

struct PublicCourse: Decodable, Identifiable, Hashable {
    var courseId: UUID
    var title: String
    var description: String
    var category: String
    var teacherName: String
    var enrolledCount: Int
    var id: UUID { courseId }
}

struct CourseProgress: Decodable, Identifiable, Hashable {
    var courseId: UUID
    var title: String
    var teacherName: String
    var progressPercentage: Double
    var isCompleted: Bool
    var id: UUID { courseId }
}

struct StudentDashboard: Decodable {
    var totalCourses: Int
    var completedCourses: Int
    var overallProgress: Double
    var enrolledCourses: [CourseProgress]
}

struct ModuleDTO: Decodable, Identifiable {
    var moduleId: UUID
    var title: String
    var lessons: [LessonSummary]
    var id: UUID { moduleId }
}

struct LessonSummary: Decodable, Identifiable, Hashable {
    var lessonId: UUID
    var title: String
    var type: String
    var id: UUID { lessonId }
}

struct CourseDetail: Decodable {
    var courseId: UUID
    var title: String
    var description: String
    var teacherName: String
    var isEnrolled: Bool
    var modules: [ModuleDTO]
}

struct LessonDetail: Decodable {
    var lessonId: UUID
    var title: String
    var type: String
    var videoUrl: String?
    var body: String?
    var documentUrl: String?
}

struct DawaPlace: Decodable, Identifiable, Hashable {
    var id: String
    var name: String
    var address: String
    var lat: Double
    var lng: Double
}

struct HeardWord: Decodable, Hashable {
    var index: Int
    var word: String
    var level: String
    var notes: [String]
}

struct Heard: Decodable {
    var state: String
    var done: Int
    var at: Int
    var words: [HeardWord]
}

struct ReciteStart: Decodable { var id: Int }

struct ArabicText: Decodable, Hashable {
    var ar: String
    var en: String
    var ur: String
}

struct ArabicLine: Decodable, Hashable {
    var who: String
    var ar: String
    var tr: String
    var en: String
    var ur: String
    var au: String?
}

struct ArabicWord: Decodable, Hashable {
    var ar: String
    var tr: String
    var en: String
    var ur: String
    var au: String?
}

struct ArabicQuiz: Decodable, Hashable {
    var q: ArabicText
    var options: [String]
    var answer: Int
}

struct ArabicLesson: Decodable, Identifiable, Hashable {
    var n: Int
    var title: ArabicText
    var intro: ArabicText
    var dialogue: [ArabicLine]
    var vocab: [ArabicWord]
    var quiz: [ArabicQuiz]
    var id: Int { n }
}

struct ArabicUnit: Decodable, Identifiable, Hashable {
    var id: String
    var book: Int
    var unit: Int
    var title: ArabicText
    var lessons: [ArabicLesson]
}

struct ArabicBook: Decodable, Identifiable, Hashable {
    var n: Int
    var units: [ArabicUnit]
    var id: Int { n }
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
