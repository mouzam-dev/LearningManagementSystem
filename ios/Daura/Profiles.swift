import CommonCrypto
import Foundation
import LocalAuthentication
import Observation
import Security

// Profiles on one device (issue #33): a parent and the children sharing an iPhone or iPad. "Myself" opens with Face ID
// or a PIN; a child's profile opens with a tap and is the same view as a child's own connected device (issue #15).
// Nothing here leaves the device. It keeps a child out of the parent's planning; it is not a security boundary.

/// Who is using the app, and whether the parent turned profiles on.
@MainActor @Observable
final class Profiles {
    static let shared = Profiles()

    enum Current: Equatable {
        /// The profile screen shows.
        case choosing
        case myself
        case child(UUID)
    }

    /// Whether a parent turned profiles on. Never on a device connected as a child's own.
    private(set) var isTurnedOn = false
    private(set) var current = Current.myself
    /// A parent opened a locked setting from a child's profile. Planning works until it is closed.
    private(set) var isVisiting = false
    /// The parent opens Myself with Face ID or Touch ID as well as the PIN. Their choice; on unless turned off.
    var usesBiometrics = UserDefaults.standard.object(forKey: biometricsKey) as? Bool ?? true {
        didSet { UserDefaults.standard.set(usesBiometrics, forKey: Self.biometricsKey) }
    }
    /// Goes up when somebody else starts using the app, so that no screen of the last person stays open.
    private(set) var turn = 0
    /// Why the profile screen came back by itself. Shown there once.
    var notice: String?

    @ObservationIgnored private weak var model: AppModel?
    /// Who used the app last, to tell a new person from the same one coming back.
    @ObservationIgnored private var last: Current?
    @ObservationIgnored private var left: Date?

    private static let onKey = "profiles.on"
    private static let childKey = "profiles.child"
    private static let biometricsKey = "profiles.biometrics"
    /// How long Myself stays open while the app is in the background.
    private static let grace: TimeInterval = 60

    private init() {}

    /// The children who practise on this device. One with a device of their own is not here: a child is in one place.
    var children: [Child] {
        let info = FamilySession.shared.info
        return ChildStore.shared.all.filter { info?.devices(of: $0.id).isEmpty ?? true }
    }
    /// With every child on a device of their own there is nobody to keep out of Myself, and no profile screen.
    var isOn: Bool { isTurnedOn && !children.isEmpty }

    var isChoosing: Bool { isOn && current == .choosing }
    var isMyself: Bool { !isOn || current == .myself }
    /// The child whose profile is open.
    var childID: UUID? { if isOn, case .child(let id) = current { id } else { nil } }
    /// Planning, changing and deleting are off: a child's profile is open, or nobody's yet.
    var isLimited: Bool { isOn && current != .myself && !isVisiting }

    /// Called once as the app starts, after the family's part of the device is known.
    func start(_ model: AppModel) {
        self.model = model
        guard UserDefaults.standard.bool(forKey: Self.onKey), !Family.isPairedDevice else { return }
        // A backup restored to another device brings the setting but not the PIN. Without one nobody could open Myself.
        guard !ProfilePIN.isMissing else {
            forget()
            return
        }
        isTurnedOn = true
        guard isOn else { return }
        // A child's profile stays; Myself never does.
        if let id = UserDefaults.standard.string(forKey: Self.childKey).flatMap(UUID.init), children.contains(where: { $0.id == id }) {
            show(.child(id))
        } else {
            show(.choosing)
        }
    }

    // MARK: Turning it on and off

    /// The parent is using the app now, and stays in Myself.
    func turnOn(pin: String) -> Bool {
        guard !Family.isPairedDevice, ProfilePIN.set(pin) else { return false }
        // The Qaida page open now is found again after a child used the app.
        if let model, model.qaidaPage > 0 { QaidaLessonStore.shared.remember(page: model.qaidaPage) }
        UserDefaults.standard.set(true, forKey: Self.onKey)
        UserDefaults.standard.removeObject(forKey: Self.childKey)
        (isTurnedOn, current, last) = (true, .myself, .myself)
        return true
    }

    /// Back to how the app is without profiles. Nothing anyone practised is touched.
    func turnOff() {
        guard isTurnedOn else { return }
        forget()
        (isTurnedOn, current, last, isVisiting, notice) = (false, .myself, nil, false, nil)
        ChildStore.shared.lock(to: FamilySession.pairedChild)
        WidgetSync.refresh()
    }

    private func forget() {
        UserDefaults.standard.removeObject(forKey: Self.onKey)
        UserDefaults.standard.removeObject(forKey: Self.childKey)
        ProfilePIN.delete()
    }

    // MARK: Switching

    /// Back to the profile screen.
    func choose(notice: String? = nil) {
        guard isOn else { return }
        self.notice = notice
        show(.choosing)
    }

    /// Only after Face ID or the PIN.
    func openMyself() {
        guard isOn else { return }
        show(.myself)
    }

    func open(_ child: Child) {
        guard isOn, children.contains(where: { $0.id == child.id }) else { return }
        show(.child(child.id))
    }

    private func show(_ next: Current) {
        isVisiting = false
        current = next
        if case .child(let id) = next {
            UserDefaults.standard.set(id.uuidString, forKey: Self.childKey)
            ChildStore.shared.select(nil)
            ChildStore.shared.lock(to: id)
        } else {
            UserDefaults.standard.removeObject(forKey: Self.childKey)
            ChildStore.shared.lock(to: nil)
            ChildStore.shared.select(nil)
        }
        if next != .choosing {
            notice = nil
            if next != last { turn += 1 }
            last = next
            model?.showQaidaPageOfProfile()
        }
        WidgetSync.refresh()
    }

    // MARK: A locked setting

    /// Only after Face ID or the PIN.
    func beginVisit() {
        guard childID != nil else { return }
        isVisiting = true
    }

    func endVisit() { isVisiting = false }

    // MARK: What happens around it

    /// The children, or the devices they have, changed: here or on another device of the family.
    func childrenChanged() {
        guard isTurnedOn else { return }
        let here = children
        if here.isEmpty {
            // Nobody to choose between any more: the app is the parent's alone.
            if current != .myself { show(.myself) }
        } else if case .child(let id) = current, !here.contains(where: { $0.id == id }) {
            let name = ChildStore.shared.all.first { $0.id == id }?.firstName
            choose(notice: name.map { "\($0) has their own device now. What was practised here is kept." }
                ?? "That child was removed by a parent. The lessons made for them are kept.")
        }
    }

    func wentToBackground() { left = left ?? Date() }

    /// The parent's view closes after a minute away. A child's stays, however long.
    func cameBack() {
        guard let left else { return }
        self.left = nil
        let away = Date().timeIntervalSince(left)
        guard isOn, away < 0 || away > Self.grace else { return }
        if isVisiting { endVisit() }
        if current == .myself { choose() }
    }
}

// MARK: - Face ID

/// Face ID or Touch ID, checked by iOS. The app only hears yes or no.
@MainActor
enum Biometrics {
    /// "Face ID" or "Touch ID" where it opens Myself: this device has it ready, and the parent wants it.
    static var name: String? { Profiles.shared.usesBiometrics && device.isReady ? device.name : nil }

    /// What this device has, and whether it can be used: not when it is not set up, or not allowed for Daura.
    static var device: (name: String?, isReady: Bool) {
        let context = LAContext()
        let isReady = context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil)
        switch context.biometryType {
        case .faceID: return ("Face ID", isReady)
        case .touchID: return ("Touch ID", isReady)
        default: return (nil, false)
        }
    }

    static var symbol: String { device.name == "Touch ID" ? "touchid" : "faceid" }

    /// Never falls back to the device passcode, which children often know.
    static func check() async -> Bool {
        let context = LAContext()
        context.localizedFallbackTitle = "Use PIN"
        return (try? await context.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: "Open the parent's part of Daura.")) ?? false
    }
}

// MARK: - The PIN

/// The parent's 4 digits, kept in the Keychain of this device only as a salted hash.
@MainActor
enum ProfilePIN {
    static let length = 4
    private static let triesKey = "profiles.wrong", untilKey = "profiles.wait"

    private static var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: "com.mujassir.daura.profiles", kSecAttrAccount as String: "pin"]
    }

    private static func read() -> (data: Data?, status: OSStatus) {
        var query = query
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var found: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &found)
        return (found as? Data, status)
    }

    /// There surely is none, rather than the Keychain not answering just now.
    static var isMissing: Bool { read().status == errSecItemNotFound }

    static func set(_ pin: String) -> Bool {
        var salt = Data(count: 16)
        guard isValid(pin), salt.withUnsafeMutableBytes({ SecRandomCopyBytes(kSecRandomDefault, 16, $0.baseAddress!) }) == errSecSuccess,
              let hash = hash(pin, salt: salt) else { return false }
        let value = [kSecValueData as String: salt + hash]
        // Changed in place, so that a failure leaves the old PIN rather than none.
        var status = SecItemUpdate(query as CFDictionary, value as CFDictionary)
        if status == errSecItemNotFound {
            var item = query.merging(value) { _, new in new }
            item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
            status = SecItemAdd(item as CFDictionary, nil)
        }
        guard status == errSecSuccess else { return false }
        clearTries()
        return true
    }

    static func delete() {
        SecItemDelete(query as CFDictionary)
        clearTries()
    }

    static func isValid(_ pin: String) -> Bool { pin.count == length && pin.allSatisfy { $0.isASCII && $0.isNumber } }

    /// Three tries, then a wait after each wrong one that grows.
    static func check(_ pin: String) -> Bool {
        guard waiting == nil, let kept = read().data, kept.count > 16, let hash = hash(pin, salt: kept.prefix(16)) else { return false }
        if hash == kept.dropFirst(16) {
            clearTries()
            return true
        }
        let wrong = UserDefaults.standard.integer(forKey: triesKey) + 1
        UserDefaults.standard.set(wrong, forKey: triesKey)
        if let wait = wait(after: wrong) { UserDefaults.standard.set(Date().addingTimeInterval(wait), forKey: untilKey) }
        return false
    }

    private static func wait(after wrong: Int) -> TimeInterval? {
        switch wrong {
        case ..<3: nil
        case 3: 30
        case 4: 60
        default: 300
        }
    }

    /// Seconds until the PIN can be tried again.
    static var waiting: Int? {
        guard let until = UserDefaults.standard.object(forKey: untilKey) as? Date,
              let longest = wait(after: UserDefaults.standard.integer(forKey: triesKey)) else { return nil }
        // Never longer than the wait itself, if the clock was changed.
        let left = min(until.timeIntervalSinceNow, longest)
        return left > 0 ? Int(left.rounded(.up)) : nil
    }

    private static func clearTries() {
        UserDefaults.standard.removeObject(forKey: triesKey)
        UserDefaults.standard.removeObject(forKey: untilKey)
    }

    private static func hash(_ pin: String, salt: Data) -> Data? {
        var out = [UInt8](repeating: 0, count: 32)
        let salt = [UInt8](salt)
        let status = CCKeyDerivationPBKDF(CCPBKDFAlgorithm(kCCPBKDF2), pin, pin.utf8.count, salt, salt.count,
                                          CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), 100_000, &out, out.count)
        return status == kCCSuccess ? Data(out) : nil
    }
}
