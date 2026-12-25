import Foundation

/// Asks the search service (search/ in the repository), which asks Claude, where in the app a question is covered.
enum AskService {
    enum Failure: Error { case limit, unreachable }

    /// Where the service is. nil when the build has none; the app then searches by words on the device.
    static let address = (Bundle.main.object(forInfoDictionaryKey: "AskAPIURL") as? String).flatMap { $0.isEmpty ? nil : URL(string: $0) }

    static let longest = 300

    /// A number made for this alone, so the service can limit how much one device asks. It says nothing about the person.
    private static var device: String {
        if let kept = UserDefaults.standard.string(forKey: "ask.device") { return kept }
        let made = UUID().uuidString
        UserDefaults.standard.set(made, forKey: "ask.device")
        return made
    }

    /// An earlier question and the places found for it, sent along so that a follow-up can be understood.
    struct Turn: Encodable { var question: String, places: [String] }

    struct Answer {
        var places: [AskPlace]
        /// There are more places than these.
        var more: Bool
        /// The question names nothing to look for.
        var broad: Bool
        /// The question asks for a number, which the AI is not trusted with.
        var count: Bool
        /// What to search the hadith books on the device for.
        var words: [String]
    }

    /// A hadith the device found, with a piece of its text, for the AI to choose from.
    struct Found: Encodable { var id: String, text: String }

    /// The most places for one question, however often more are asked for.
    static let most = 20

    /// `shown` are the places already found for the same question, to get others.
    static func ask(_ question: String, earlier: [Turn], shown: [AskPlace] = [], hadith: Bool = false) async throws -> Answer {
        struct Question: Encodable { var question: String, device: String, earlier: [Turn], shown: [String], hadith: Bool }
        struct Reply: Decodable { var places: [String], more: Bool, broad: Bool, count: Bool, words: [String]? }
        let reply: Reply = try await post("v1/ask", Question(question: question, device: device, earlier: earlier, shown: shown.map(\.id), hadith: hadith))
        return Answer(places: reply.places.compactMap(AskPlace.init(id:)), more: reply.more, broad: reply.broad, count: reply.count, words: reply.words ?? [])
    }

    /// The ids of those that are about the question, the best first.
    static func choose(_ found: [Found], for question: String, earlier: [Turn]) async throws -> [String] {
        struct Question: Encodable { var question: String, device: String, earlier: [Turn], found: [Found] }
        struct Reply: Decodable { var places: [String] }
        let reply: Reply = try await post("v1/hadith", Question(question: question, device: device, earlier: earlier, found: found))
        return reply.places
    }

    private static func post<Reply: Decodable>(_ path: String, _ body: some Encodable) async throws -> Reply {
        guard let address else { throw Failure.unreachable }
        var request = URLRequest(url: address.appending(path: path), timeoutInterval: 20)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONEncoder().encode(body)
        let data: Data, response: URLResponse
        do {
            (data, response) = try await URLSession.shared.data(for: request)
        } catch {
            if Task.isCancelled { throw CancellationError() }
            throw Failure.unreachable
        }
        let status = (response as? HTTPURLResponse)?.statusCode
        if status == 429 { throw Failure.limit }
        guard status == 200, let reply = try? JSONDecoder().decode(Reply.self, from: data) else { throw Failure.unreachable }
        return reply
    }
}
