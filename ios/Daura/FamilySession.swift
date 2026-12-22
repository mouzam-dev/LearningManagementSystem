import Foundation
import Observation
#if canImport(Security)
import Security
#endif

/// What this device is in a family: nothing (the app as it always was), a parent's, or one child's.
enum FamilyRole: Equatable {
    case none
    case parent
    case child(UUID)
}

/// Short questions the rest of the app asks.
@MainActor
enum Family {
    /// The child's view: a child's own device, or a child's profile on a shared one (issue #33). It practises and shows
    /// the child's progress, and leaves planning to the parent.
    static var isChildDevice: Bool { isPairedDevice || Profiles.shared.isLimited }
    /// Only a device connected with a parent's code.
    static var isPairedDevice: Bool { FamilySession.shared.isPairedDevice }
    /// Whether lessons can be planned, changed or deleted here, and results deleted (issue #15's table).
    static var canPlan: Bool { !isChildDevice }
}

/// The parent's sign-in or the child's device key, and what the service last said about the family.
@MainActor @Observable
final class FamilySession {
    static let shared = FamilySession()

    private(set) var role = FamilyRole.none
    private(set) var info: FamilyInfo?
    private(set) var options = FamilySignInOptions()
    /// Why the device left the family, when it was not the person's own doing. Shown once.
    var notice: String?

    @ObservationIgnored private var key: String?

    var api: FamilyAPI { FamilyAPI(key: key) }
    var isPairedDevice: Bool { if case .child = role { true } else { false } }
    var isParent: Bool { role == .parent }
    /// The full name on the parent's account. nil without an account, or one made with an email that has no name.
    var parentName: String? {
        guard let name = info?.account?.name, !name.isEmpty else { return nil }
        return name
    }
    /// A parent agrees before anything about a child is kept on the service.
    var needsConsent: Bool { role == .parent && info?.family.consentAt == nil }
    /// A parent's device with the family ready: the children are then added and changed on the Family screen.
    var managesChildren: Bool { FamilyAPI.isSetUp && role == .parent && !needsConsent }
    /// Voice recordings leave the device only when a parent has turned this on.
    var recordingsOn: Bool { info?.family.recordings ?? false }
    /// Camera clips too, which go with the voice.
    var videosOn: Bool { recordingsOn && info?.family.videos ?? false }

    private static let folder = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Family", isDirectory: true)
    private static let infoFile = folder.appendingPathComponent("family.json")
    /// The child a device belongs to. Read by `ChildStore` as it starts, so it is a plain setting.
    nonisolated static let childKey = "family.child"
    private static let roleKey = "family.role"

    /// The child this device was connected for, if it was.
    nonisolated static var pairedChild: UUID? { UserDefaults.standard.string(forKey: childKey).flatMap(UUID.init) }

    private init() {
        guard FamilyAPI.isSetUp, let saved = FamilyKeychain.read() else {
            // Without its key (after restoring from a backup, say) the device is on its own again.
            UserDefaults.standard.removeObject(forKey: Self.roleKey)
            UserDefaults.standard.removeObject(forKey: Self.childKey)
            return
        }
        key = saved
        if let child = Self.pairedChild {
            role = .child(child)
        } else if UserDefaults.standard.string(forKey: Self.roleKey) == "parent" {
            role = .parent
        } else {
            // A key left in the Keychain by an earlier install.
            key = nil
            FamilyKeychain.delete()
            return
        }
        if let data = try? Data(contentsOf: Self.infoFile) { info = try? FamilyJSON.decoder.decode(FamilyInfo.self, from: data) }
    }

    private func keep(_ info: FamilyInfo?) {
        self.info = info
        defer { Profiles.shared.childrenChanged() } // a child may have a device of their own now, or no longer
        guard let info, let data = try? FamilyJSON.encoder.encode(info) else {
            try? FileManager.default.removeItem(at: Self.infoFile)
            return
        }
        try? FileManager.default.createDirectory(at: Self.folder, withIntermediateDirectories: true)
        try? data.write(to: Self.infoFile, options: .atomic)
    }

    // MARK: A parent

    /// Which ways of signing in the service offers.
    func loadOptions() async {
        if let found: FamilySignInOptions = try? await FamilyAPI().get("v1/auth/options") { options = found }
    }

    struct AppleSignIn: Encodable { var identityToken: String; var nonce: String; var name: String?; var deviceName: String }
    struct GoogleSignIn: Encodable { var idToken: String; var deviceName: String }
    struct EmailStart: Encodable { var email: String }
    struct EmailVerify: Encodable { var email: String; var code: String; var deviceName: String }

    func signIn(apple token: String, nonce: String, name: String?) async throws {
        try await signedIn(FamilyAPI().send("POST", "v1/auth/apple", body: AppleSignIn(identityToken: token, nonce: nonce, name: name, deviceName: Self.deviceName)))
    }

    func signIn(google token: String) async throws {
        try await signedIn(FamilyAPI().send("POST", "v1/auth/google", body: GoogleSignIn(idToken: token, deviceName: Self.deviceName)))
    }

    func sendCode(to email: String) async throws {
        try await FamilyAPI().call("POST", "v1/auth/email/start", body: EmailStart(email: email))
    }

    func signIn(email: String, code: String) async throws {
        try await signedIn(FamilyAPI().send("POST", "v1/auth/email/verify", body: EmailVerify(email: email, code: code, deviceName: Self.deviceName)))
    }

    private func signedIn(_ result: FamilySignedIn) async throws {
        FamilySync.shared.reset()
        key = result.token
        FamilyKeychain.write(result.token)
        UserDefaults.standard.set("parent", forKey: Self.roleKey)
        role = .parent
        try await load()
        await FamilySync.shared.sync()
    }

    private struct FamilyUpdate: Encodable {
        var consent: Bool?
        var recordings: Bool?
        var videos: Bool?
        var timeZone: String?
    }

    /// Fetches the family, and tells the service the time zone so the weekly summary comes on Sunday evening here.
    func load() async throws {
        guard role != .none else { return }
        if role == .parent, info?.family.timeZone != TimeZone.current.identifier {
            keep(try await api.send("PATCH", "v1/family", body: FamilyUpdate(timeZone: TimeZone.current.identifier)))
        } else {
            keep(try await api.get("v1/family"))
        }
    }

    /// The same, quietly: for when the app opens.
    func refresh() async {
        do {
            try await load()
        } catch let error as FamilyError where error.isSignedOut {
            keyRefused(error)
        } catch {
            // Offline: what was known before still stands.
        }
    }

    /// The parent agrees to the children's results being kept on the service. Then what is on this device is sent.
    func agree() async throws {
        keep(try await api.send("PATCH", "v1/family", body: FamilyUpdate(consent: true, timeZone: TimeZone.current.identifier)))
        await FamilySync.shared.sync()
    }

    func setRecordings(_ on: Bool) async throws {
        keep(try await api.send("PATCH", "v1/family", body: FamilyUpdate(recordings: on)))
        await FamilySync.shared.sync()
    }

    /// Turning video on turns the voice on with it, and turning the voice off turns video off: the service sees to it.
    func setVideos(_ on: Bool) async throws {
        keep(try await api.send("PATCH", "v1/family", body: FamilyUpdate(videos: on)))
        await FamilySync.shared.sync()
    }

    private struct AccountUpdate: Encodable { var notifyLessons: Bool?; var notifyWeekly: Bool? }
    private struct AccountAnswer: Decodable { var account: FamilyAccount }

    func setAlerts(lessons: Bool? = nil, weekly: Bool? = nil) async throws {
        let answer: AccountAnswer = try await api.send("PATCH", "v1/account", body: AccountUpdate(notifyLessons: lessons, notifyWeekly: weekly))
        guard var info else { return }
        info.account = answer.account
        keep(info)
    }

    /// "Connect a device": a code for one child, shown as a QR code and as letters. Good for a few minutes, once.
    func connectCode(for child: UUID) async throws -> FamilyPairing {
        // The child has to be on the service before a device can be theirs.
        await FamilySync.shared.sync()
        return try await api.send("POST", "v1/children/\(child.uuidString.lowercased())/pairing", body: [String: String]())
    }

    /// Disconnects a child's device, such as a lost one. Its key stops working at once.
    func disconnect(_ device: FamilyInfo.ConnectedDevice) async throws {
        try await api.call("DELETE", "v1/devices/\(device.id)")
        try await load()
    }

    /// A code for a second parent to join with.
    func invite() async throws -> FamilyInvite {
        try await api.send("POST", "v1/family/invites", body: [String: String]())
    }

    func join(code: String) async throws {
        try await api.call("POST", "v1/family/join", body: ["code": code])
        FamilySync.shared.reset()
        try await load()
        await FamilySync.shared.sync()
    }

    func remove(_ member: FamilyInfo.Member) async throws {
        try await api.call("DELETE", "v1/family/members/\(member.id)")
        if member.me { FamilySync.shared.reset() }
        try await load()
    }

    /// Signs out on this device. The lessons and results here stay, as do those on the service.
    func signOut() async {
        try? await api.call("POST", "v1/auth/signout")
        leave()
    }

    /// "Delete my family's data": everything kept on the service for the family. What is on this device stays.
    func deleteFamilyData() async throws {
        try await api.call("POST", "v1/family/erase", body: ["confirm": true])
        FamilySync.shared.reset()
        try await load()
    }

    /// Deletes the account, and with it the family's data if this parent made the family.
    func deleteAccount() async throws {
        try await api.call("DELETE", "v1/account")
        leave()
    }

    // MARK: A child's device

    private struct PairRequest: Encodable { var code: String; var name: String; var platform: String }

    /// Makes this the child's device with the code from a parent's phone. No email and no password.
    func connect(code: String) async throws {
        let paired: FamilyPaired = try await FamilyAPI().send("POST", "v1/pair", body: PairRequest(code: code, name: Self.deviceName, platform: Self.platform))
        guard let id = paired.child["id"]?.string.flatMap(UUID.init) else { throw FamilyError.server(status: 500, code: "server_error", message: "Something went wrong. Try again.") }
        FamilySync.shared.reset()
        key = paired.key
        FamilyKeychain.write(paired.key)
        UserDefaults.standard.set(id.uuidString, forKey: Self.childKey)
        UserDefaults.standard.removeObject(forKey: Self.roleKey)
        keep(FamilyInfo(role: "child", account: nil, family: paired.family, members: nil, devices: nil, child: paired.child))
        role = .child(id)
        // The child is on the device from the first moment, before the first sync.
        FamilySync.shared.local?.apply([FamilyChange(type: "child", id: id.uuidString.lowercased(), changedAt: nil, deleted: nil, data: paired.child)])
        FamilyDevice.locked(to: id)
        // The device is the child's now. Their lessons follow, without anyone waiting on the code.
        Task { await FamilySync.shared.sync() }
    }

    /// Disconnects this device itself. What the child did stays on it.
    func disconnectThisDevice() async {
        try? await api.call("DELETE", "v1/device")
        leave()
    }

    // MARK: Leaving

    /// The service refused the key: the parent's session ended, or a parent disconnected this device.
    func keyRefused(_ error: FamilyError) {
        guard role != .none else { return }
        notice = isPairedDevice
            ? "A parent disconnected this \(FamilyDevice.kind). What was practised here stays on it."
            : "You were signed out of your family. Sign in again to go on sharing lessons."
        leave()
    }

    private func leave() {
        key = nil
        FamilyKeychain.delete()
        UserDefaults.standard.removeObject(forKey: Self.roleKey)
        UserDefaults.standard.removeObject(forKey: Self.childKey)
        role = .none
        keep(nil)
        FamilySync.shared.reset()
        FamilyDevice.locked(to: nil)
    }

    /// The service says with every sync whether recordings are on, so a child's device learns of a change.
    func heard(recordings: Bool, videos: Bool) {
        guard var info, info.family.recordings != recordings || info.family.videos ?? false != videos else { return }
        info.family.recordings = recordings
        info.family.videos = videos
        keep(info)
    }

    static var deviceName: String { FamilyDevice.name }
    static var platform: String { FamilyDevice.kind == "iPad" ? "iPadOS" : "iOS" }
}

/// The key, kept in the Keychain: it is the only thing that lets this device into the family.
enum FamilyKeychain {
    private static let account = "family-key"

    #if canImport(Security)
    private static var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "com.mujassir.daura.family", kSecAttrAccount as String: account]
    }

    static func read() -> String? {
        var query = query
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var found: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &found) == errSecSuccess, let data = found as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func write(_ key: String) {
        SecItemDelete(query as CFDictionary)
        var item = query
        item[kSecValueData as String] = Data(key.utf8)
        // Sync runs when a notification wakes the app, which can be before the device is unlocked again.
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    static func delete() {
        SecItemDelete(query as CFDictionary)
    }
    #else
    // Where there is no Keychain (the tests that run on Linux), a file stands in.
    private static var file: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Family/\(account)")
    }

    static func read() -> String? { try? String(contentsOf: file, encoding: .utf8) }

    static func write(_ key: String) {
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? key.write(to: file, atomically: true, encoding: .utf8)
    }

    static func delete() { try? FileManager.default.removeItem(at: file) }
    #endif
}
