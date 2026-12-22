import Foundation
#if canImport(FoundationNetworking)
import FoundationNetworking
#endif

// The family service (family/ in this repository): the only server the family features talk to. What is behind it
// can change without an app update.

enum FamilyError: LocalizedError, Equatable {
    /// The service answered with an error: its status, a code to act on, and a sentence for people.
    case server(status: Int, code: String, message: String)
    case offline
    /// This build has no family service to talk to.
    case notSetUp

    var errorDescription: String? {
        switch self {
        case .server(_, _, let message): message
        case .offline: "No connection. Check the internet and try again."
        case .notSetUp: "Family sharing is not available in this version."
        }
    }

    var code: String? {
        if case .server(_, let code, _) = self { return code }
        return nil
    }

    /// The key is no longer good: the parent's session ended, or this device was disconnected.
    var isSignedOut: Bool {
        if case .server(let status, _, _) = self { return status == 401 }
        return false
    }
}

/// Any JSON. Lessons, attempts and tracks travel as the app keeps them, and the service stores them as they come.
enum JSONValue: Codable, Hashable, Sendable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case array([JSONValue])
    case object([String: JSONValue])

    init(from decoder: Decoder) throws {
        let value = try decoder.singleValueContainer()
        if value.decodeNil() {
            self = .null
        } else if let bool = try? value.decode(Bool.self) {
            self = .bool(bool)
        } else if let number = try? value.decode(Double.self) {
            self = .number(number)
        } else if let string = try? value.decode(String.self) {
            self = .string(string)
        } else if let array = try? value.decode([JSONValue].self) {
            self = .array(array)
        } else {
            self = .object(try value.decode([String: JSONValue].self))
        }
    }

    func encode(to encoder: Encoder) throws {
        var value = encoder.singleValueContainer()
        switch self {
        case .null: try value.encodeNil()
        case .bool(let bool): try value.encode(bool)
        // Whole numbers go as whole numbers, so that "tries": 2 comes back as 2.
        case .number(let number):
            if number.rounded() == number, abs(number) < 9_007_199_254_740_992 { try value.encode(Int64(number)) } else { try value.encode(number) }
        case .string(let string): try value.encode(string)
        case .array(let array): try value.encode(array)
        case .object(let object): try value.encode(object)
        }
    }

    subscript(key: String) -> JSONValue? {
        if case .object(let object) = self { return object[key] }
        return nil
    }

    var string: String? { if case .string(let string) = self { string } else { nil } }
    var bool: Bool? { if case .bool(let bool) = self { bool } else { nil } }
    var number: Double? { if case .number(let number) = self { number } else { nil } }
    var array: [JSONValue]? { if case .array(let array) = self { array } else { nil } }
    var object: [String: JSONValue]? { if case .object(let object) = self { object } else { nil } }

    /// A value of the app as JSON, with dates as the app's own files write them.
    static func from<T: Encodable>(_ value: T) -> JSONValue? {
        guard let data = try? FamilyJSON.encoder.encode(value) else { return nil }
        return try? JSONDecoder().decode(JSONValue.self, from: data)
    }

    func decoded<T: Decodable>(as type: T.Type = T.self) -> T? {
        guard let data = try? JSONEncoder().encode(self) else { return nil }
        return try? FamilyJSON.decoder.decode(type, from: data)
    }
}

enum FamilyJSON {
    /// Sorted keys, so the same record always makes the same text and a change can be told by comparing.
    static let encoder: JSONEncoder = {
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .iso8601
        encoder.outputFormatting = [.sortedKeys]
        return encoder
    }()

    /// Times come with or without parts of a second: the app writes whole seconds, the service milliseconds.
    static let decoder: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let text = try decoder.singleValueContainer().decode(String.self)
            guard let date = FamilyJSON.date(text) else {
                throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Not a time: \(text)"))
            }
            return date
        }
        return decoder
    }()

    static func date(_ text: String) -> Date? {
        let plain = ISO8601DateFormatter()
        if let date = plain.date(from: text) { return date }
        let fraction = ISO8601DateFormatter()
        fraction.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return fraction.date(from: text)
    }

    /// A time in UTC, as the service keeps it.
    static func text(_ date: Date) -> String {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter.string(from: date)
    }

    /// A calendar day where the device is, such as 2026-12-22: practice counts for the child's own day.
    static func day(_ date: Date, calendar: Calendar = .current) -> String {
        let parts = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year ?? 0, parts.month ?? 0, parts.day ?? 0)
    }
}

struct FamilyAPI: Sendable {
    /// Where the family service is, from the app's Info.plist (`FamilyAPIURL`). nil in a build without one, which
    /// hides everything about families: the app stays fully usable on one device without an account.
    nonisolated(unsafe) static var base: URL? = (Bundle.main.object(forInfoDictionaryKey: "FamilyAPIURL") as? String)
        .flatMap { $0.hasPrefix("http") ? URL(string: $0) : nil }

    static var isSetUp: Bool { base != nil }

    /// The parent's or the device's key. nil for signing in and for connecting a device.
    var key: String?

    private struct Failure: Decodable {
        struct Detail: Decodable { var code: String; var message: String }
        var error: Detail
    }

    private struct Nothing: Encodable {}

    private func request(_ method: String, _ path: String, query: [String: String] = [:]) throws -> URLRequest {
        guard let base = Self.base, var parts = URLComponents(url: base.appendingPathComponent(path), resolvingAgainstBaseURL: false) else { throw FamilyError.notSetUp }
        if !query.isEmpty { parts.queryItems = query.map { URLQueryItem(name: $0.key, value: $0.value) } }
        var request = URLRequest(url: parts.url!)
        request.httpMethod = method
        request.timeoutInterval = 30
        if let key { request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization") }
        return request
    }

    private func perform(_ request: URLRequest, upload: Data? = nil) async throws -> Data {
        let data: Data, response: URLResponse
        do {
            if let upload {
                (data, response) = try await URLSession.shared.upload(for: request, from: upload)
            } else {
                (data, response) = try await URLSession.shared.data(for: request)
            }
        } catch {
            throw FamilyError.offline
        }
        guard let http = response as? HTTPURLResponse else { throw FamilyError.offline }
        if (200..<300).contains(http.statusCode) { return data }
        if let failure = try? JSONDecoder().decode(Failure.self, from: data) {
            throw FamilyError.server(status: http.statusCode, code: failure.error.code, message: failure.error.message)
        }
        throw FamilyError.server(status: http.statusCode, code: "server_error", message: "Something went wrong. Try again.")
    }

    @discardableResult
    func send<Body: Encodable, T: Decodable>(_ method: String, _ path: String, body: Body, query: [String: String] = [:], as type: T.Type = T.self) async throws -> T {
        var request = try request(method, path, query: query)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let data = try await perform(request, upload: try FamilyJSON.encoder.encode(body))
        return try FamilyJSON.decoder.decode(T.self, from: data.isEmpty ? Data("{}".utf8) : data)
    }

    func get<T: Decodable>(_ path: String, query: [String: String] = [:], as type: T.Type = T.self) async throws -> T {
        try FamilyJSON.decoder.decode(T.self, from: try await perform(try request("GET", path, query: query)))
    }

    /// A request whose answer does not matter beyond having worked.
    func call(_ method: String, _ path: String) async throws {
        var request = try request(method, path)
        if method != "GET" && method != "DELETE" {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            _ = try await perform(request, upload: Data("{}".utf8))
        } else {
            _ = try await perform(request)
        }
    }

    func call<Body: Encodable>(_ method: String, _ path: String, body: Body) async throws {
        var request = try request(method, path)
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        _ = try await perform(request, upload: try FamilyJSON.encoder.encode(body))
    }

    /// `free`: only over a network that costs nothing by the megabyte, for videos.
    func upload(_ path: String, file: Data, type: String, free: Bool = false) async throws {
        var request = try request("PUT", path)
        request.setValue(type, forHTTPHeaderField: "Content-Type")
        request.allowsExpensiveNetworkAccess = !free
        _ = try await perform(request, upload: file)
    }

    func download(_ path: String, free: Bool = false) async throws -> Data {
        var request = try request("GET", path)
        request.allowsExpensiveNetworkAccess = !free
        return try await perform(request)
    }
}

// MARK: - What the service says

/// A parent's account.
struct FamilyAccount: Codable, Hashable {
    var id: String
    var email: String?
    var name: String?
    var notifyLessons: Bool?
    var notifyWeekly: Bool?
}

struct FamilySignedIn: Decodable {
    var token: String
    var created: Bool
    var account: FamilyAccount
}

/// Which ways of signing in the service offers.
struct FamilySignInOptions: Codable, Hashable {
    var apple = true
    var google = false
    var email = false
}

/// The family as a parent sees it, or as much of it as a child's device is told.
struct FamilyInfo: Codable, Hashable {
    struct Settings: Codable, Hashable {
        var id: String?
        var recordings: Bool
        var videos: Bool?
        var timeZone: String?
        /// When a parent agreed to keep the children's results on the service. nil until then.
        var consentAt: String?
    }

    struct Member: Codable, Hashable, Identifiable {
        var id: String
        var role: String
        var name: String?
        var email: String?
        var me: Bool
    }

    struct ConnectedDevice: Codable, Hashable, Identifiable {
        var id: String
        var childId: String
        var name: String
        var platform: String?
        var connectedAt: Date?
        var lastSeenAt: Date?
    }

    /// owner, parent or child.
    var role: String
    var account: FamilyAccount?
    var family: Settings
    var members: [Member]?
    var devices: [ConnectedDevice]?
    /// On a child's device: the child it belongs to.
    var child: JSONValue?

    var isOwner: Bool { role == "owner" }
}

/// The code behind "Connect a device".
struct FamilyPairing: Decodable, Hashable {
    var code: String
    var link: String
    var expiresAt: Date
}

struct FamilyPaired: Decodable {
    var key: String
    var child: JSONValue
    var family: FamilyInfo.Settings
}

struct FamilyInvite: Decodable, Hashable {
    var code: String
    var expiresAt: Date
}

/// How the children are doing, from the service's daily summaries.
struct FamilyOverview: Codable, Hashable {
    struct Today: Codable, Hashable {
        var attempts: Int
        var seconds: Double
        var score: Double?
        var passed: Int
        var kinds: [String]
    }

    struct Day: Codable, Hashable {
        var day: String
        var seconds: Double
    }

    struct Missed: Codable, Hashable {
        var kind: String
        var item: String
    }

    struct Entry: Codable, Hashable, Identifiable {
        var id: String
        var name: String
        var today: Today
        var week: [Day]
        var streak: Int
        var lastPractisedAt: Date?
        var missed: [Missed]
        var devices: Int
    }

    var day: String
    var children: [Entry]
}

/// One record going to the service or coming from it.
struct FamilyChange: Codable, Hashable {
    /// child, lesson, attempt, track or comment.
    var type: String
    var id: String
    var changedAt: String?
    var deleted: Bool?
    var data: JSONValue?
}

struct FamilySyncRequest: Encodable {
    var cursor: Int
    /// Asks for everything, this device's own changes included: for a device starting again.
    var full: Bool?
    var changes: [FamilyChange]
}

struct FamilySyncResponse: Decodable {
    struct Rejected: Decodable {
        var type: String
        var id: String
        /// forbidden, invalid, stale, deleted or gone.
        var reason: String
    }

    struct Settings: Decodable { var recordings: Bool; var videos: Bool? }

    var cursor: Int
    var more: Bool
    var changes: [FamilyChange]
    var rejected: [Rejected]
    var family: Settings
}

struct FamilyRecordingList: Decodable {
    struct File: Decodable { var name: String; var size: Int }
    var recordings: [File]
}
