import Foundation
import LocalAuthentication
import Observation

// Profiles on one device (issue #33): a parent and the children sharing an iPhone or iPad. "Myself" opens with Face ID
// or Touch ID; a child's profile opens with a tap and is the same view as a child's own connected device (issue #15).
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
    /// Face ID guards Myself and the parent's settings. Off until a parent turns it on: anyone opens any profile.
    private(set) var isLocked = UserDefaults.standard.bool(forKey: lockedKey)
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
    private static let lockedKey = "profiles.locked"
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
        isTurnedOn = true
        guard isOn else { return }
        // A child's profile stays; Myself never does, and the profile screen asks.
        if let id = UserDefaults.standard.string(forKey: Self.childKey).flatMap(UUID.init), children.contains(where: { $0.id == id }) {
            show(.child(id))
        } else {
            show(.choosing)
        }
    }

    // MARK: Turning it on and off

    /// The parent is using the app now, and stays in Myself. The lock is a choice of its own, made after this.
    func turnOn() {
        guard !Family.isPairedDevice else { return }
        setLocked(false)
        // The Qaida page open now is found again after a child used the app.
        if let model, model.qaidaPage > 0 { QaidaLessonStore.shared.remember(page: model.qaidaPage) }
        UserDefaults.standard.set(true, forKey: Self.onKey)
        UserDefaults.standard.removeObject(forKey: Self.childKey)
        (isTurnedOn, current, last) = (true, .myself, .myself)
    }

    /// Only after the parent's check, both ways.
    func setLocked(_ locked: Bool) {
        isLocked = locked
        UserDefaults.standard.set(locked, forKey: Self.lockedKey)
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
    }

    // MARK: Switching

    /// Back to the profile screen.
    func choose(notice: String? = nil) {
        guard isOn else { return }
        self.notice = notice
        show(.choosing)
    }

    /// Only after the parent's check.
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

    /// Only after the parent's check.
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

    /// The parent's view closes after a minute away, if it is locked. A child's stays, however long.
    func cameBack() {
        guard let left else { return }
        self.left = nil
        let away = Date().timeIntervalSince(left)
        guard isOn, isLocked, away < 0 || away > Self.grace else { return }
        if isVisiting { endVisit() }
        if current == .myself { choose() }
    }
}

// MARK: - The lock

/// Face ID or Touch ID, checked by iOS. The app only hears yes or no.
@MainActor
enum Biometrics {
    /// "Face ID" or "Touch ID"; nil where it is not set up, or not allowed for Daura.
    static var name: String? {
        let context = LAContext()
        guard context.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) else { return nil }
        switch context.biometryType {
        case .faceID: return "Face ID"
        case .touchID: return "Touch ID"
        default: return nil
        }
    }

    static var symbol: String { name == "Touch ID" ? "touchid" : "faceid" }

    /// What opens Myself.
    static var lock: String { name ?? "\(Device.name) passcode" }

    /// Where Face ID does not work, iOS offers the device's passcode, so that a parent is never locked out.
    static func check() async -> Bool {
        (try? await LAContext().evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Open the parent's part of Daura.")) ?? false
    }

    /// Without a passcode the device has no Face ID either, and there is nothing to lock Myself with.
    static var hasPasscode: Bool { LAContext().canEvaluatePolicy(.deviceOwnerAuthentication, error: nil) }
}
