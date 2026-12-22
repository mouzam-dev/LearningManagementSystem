import CoreImage.CIFilterBuiltins
import SwiftUI
import UserNotifications

/// Where the family features meet the rest of the app and the device.
@MainActor
enum FamilyDevice {
    /// What a parent sees in the list of connected devices.
    static var name: String { UIDevice.current.name }
    static var kind: String { Device.name }

    /// Called once as the app starts.
    static func start() {
        FamilySync.shared.local = FamilyStores.shared
        // Only a device that still holds its key is a child's: one restored from a backup does not.
        // A shared device's profiles lock it to a child afterwards (`Profiles.start`).
        if case .child(let id) = FamilySession.shared.role { ChildStore.shared.lock(to: id) } else { ChildStore.shared.lock(to: nil) }
        UNUserNotificationCenter.current().delegate = FamilyAlerts.shared
    }

    /// The device became a child's, or stopped being one.
    static func locked(to id: UUID?) {
        // A connected device has one child and no Myself, so no profiles. Signing out leaves an open profile as it is.
        if id != nil { Profiles.shared.turnOff() }
        ChildStore.shared.lock(to: id ?? Profiles.shared.childID)
        if id != nil { UIApplication.shared.registerForRemoteNotifications() }
    }

    /// Lessons or results arrived from another device.
    static func changed() {
        WidgetSync.refresh()
    }

    /// The app came to the front: fetch what the family did meanwhile, and send what waits here.
    static func opened() {
        guard FamilySession.shared.role != .none else { return }
        Task {
            await FamilySession.shared.refresh()
            await FamilySync.shared.sync()
        }
    }

    /// Asks a parent whether the app may alert them when a child finishes a lesson.
    static func askForAlerts() {
        Task {
            _ = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
            UIApplication.shared.registerForRemoteNotifications()
        }
    }
}

/// Receives the device's address for notifications, and the quiet notifications that say something changed.
final class FamilyAppDelegate: NSObject, UIApplicationDelegate {
    private struct Registration: Encodable {
        var token: String
        var environment: String
    }

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        // The address can change, so it is asked for at every launch. This shows nothing to the person.
        if FamilySession.shared.role != .none { application.registerForRemoteNotifications() }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        #if DEBUG
        let environment = "development"
        #else
        let environment = "production"
        #endif
        Task { @MainActor in
            guard FamilySession.shared.role != .none else { return }
            try? await FamilySession.shared.api.call("POST", "v1/push", body: Registration(token: token, environment: environment))
        }
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        // Without notifications the app still syncs whenever it is opened.
    }

    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any]) async -> UIBackgroundFetchResult {
        guard await FamilySync.shared.sync() else { return .failed }
        await FamilySync.shared.finishTransfers()
        return .newData
    }
}

/// "Sara finished a lesson" was tapped: the lesson to open, once a parent is the one looking.
@MainActor @Observable
final class FamilyAlerts: NSObject, UNUserNotificationCenterDelegate {
    static let shared = FamilyAlerts()

    struct Result: Hashable, Identifiable {
        var lesson: UUID
        var isQaida: Bool
        var id: UUID { lesson }
    }

    var tapped: Result?

    // Not the async form: it finishes off the main thread, where UIKit stops the app.
    nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                            withCompletionHandler done: @escaping @Sendable () -> Void) {
        let info = response.notification.request.content.userInfo
        let isQaida = info["practice"] as? String == "qaida"
        let lesson = info["kind"] as? String == "attempt" ? (info["lessonId"] as? String).flatMap(UUID.init) : nil
        DispatchQueue.main.async {
            if let lesson { FamilyAlerts.shared.tapped = Result(lesson: lesson, isQaida: isQaida) }
            done()
        }
    }
}

extension View {
    /// Hidden on a child's own device and in a child's profile: planning, changing and deleting are a parent's (issue #15).
    @ViewBuilder func parentOnly() -> some View {
        if !Family.isChildDevice { self }
    }
}

/// A QR code for some text.
enum QRCode {
    static func image(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage?.transformed(by: CGAffineTransform(scaleX: 12, y: 12)),
              let image = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: image)
    }
}

/// A link that connects a device: daura://pair?code=ABCD2345. The Camera app opens it from the parent's QR code.
enum FamilyLink {
    static func code(from url: URL) -> String? {
        guard url.scheme == "daura", url.host() == "pair" else { return nil }
        return URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first { $0.name == "code" }?.value
    }

    /// A code as it is typed: capitals, with a space after the fourth, however many the person adds. A link that was
    /// pasted becomes its code.
    static func spaced(_ text: String, was old: String) -> String {
        let letters = String((code(in: text) ?? text.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }).prefix(8))
        guard letters.count >= 4 else { return letters }
        // Deleting back over the space takes it away, or nobody could get past it.
        if letters.count == 4, text.count < old.count { return letters }
        return "\(letters.prefix(4)) \(letters.dropFirst(4))"
    }

    /// The code in whatever a camera read or a person typed: a link, or the letters themselves.
    static func code(in text: String) -> String? {
        if let url = URL(string: text.trimmingCharacters(in: .whitespacesAndNewlines)), let code = code(from: url) { return code }
        let letters = text.uppercased().filter { $0.isLetter || $0.isNumber }
        return letters.count == 8 ? letters : nil
    }
}
