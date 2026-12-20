import Foundation
import CoreLocation
import Observation
import UserNotifications

@MainActor
@Observable
final class AppModel {
    var token: String?
    var user: AuthUser?
    var authError: String?
    var location: CLLocation?
    var placeName = "Your location"
    var locationError: String?
    var azanEnabled = UserDefaults.standard.bool(forKey: "azan")
    var qaidaPage = UserDefaults.standard.integer(forKey: "qaida-page")
    /// Set the first time the Qaida is opened (or if a page was already saved), so Today shows it only once begun.
    var qaidaStarted = UserDefaults.standard.bool(forKey: "qaida-started") || UserDefaults.standard.integer(forKey: "qaida-page") > 0

    private let locator = Locator()

    var client: APIClient { APIClient(token: token) }
    var isSignedIn: Bool { token != nil }

    init() {
        token = Keychain.read("access")
        if let data = UserDefaults.standard.data(forKey: "user") {
            user = try? JSONDecoder().decode(AuthUser.self, from: data)
        }
        locator.onUpdate = { [weak self] location, name in
            self?.location = location
            if let name { self?.placeName = name }
            self?.locationError = nil
            self?.savePlace()
            Task { await self?.renewAzan() }
        }
        locator.onError = { [weak self] message in
            self?.locationError = message
        }
        restorePlace()
    }

    func locate() {
        locator.request()
    }

    func login(email: String, password: String) async {
        authError = nil
        do {
            let response = try await APIClient().postJSON(API.url("auth/login"), body: LoginBody(email: email, password: password), as: AuthResponse.self)
            try apply(response)
        } catch {
            authError = error.localizedDescription
        }
    }

    func register(first: String, last: String, email: String, password: String) async {
        authError = nil
        do {
            let body = RegisterBody(firstName: first, lastName: last, email: email, password: password, role: "Student")
            let response = try await APIClient().postJSON(API.url("auth/register"), body: body, as: AuthResponse.self)
            if response.accessToken == nil {
                authError = response.message.isEmpty ? "Account created. Sign in after it is approved." : response.message
                return
            }
            try apply(response)
        } catch {
            authError = error.localizedDescription
        }
    }

    func signOut() {
        token = nil
        user = nil
        Keychain.delete("access")
        UserDefaults.standard.removeObject(forKey: "user")
    }

    func rememberQaida(_ page: Int) {
        qaidaPage = page
        UserDefaults.standard.set(page, forKey: "qaida-page")
        markQaidaStarted()
    }

    func markQaidaStarted() {
        guard !qaidaStarted else { return }
        qaidaStarted = true
        UserDefaults.standard.set(true, forKey: "qaida-started")
    }

    func setAzan(_ on: Bool) async {
        azanEnabled = on
        UserDefaults.standard.set(on, forKey: "azan")
        if on {
            let granted = try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
            if granted != true {
                azanEnabled = false
                UserDefaults.standard.set(false, forKey: "azan")
                return
            }
        }
        await renewAzan()
    }

    func renewAzan() async {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: (0..<40).map { "azan-\($0)" })
        guard azanEnabled, let location else { return }
        var index = 0
        let calendar = Calendar.current
        for offset in 0..<7 {
            guard let day = calendar.date(byAdding: .day, value: offset, to: Date()) else { continue }
            for prayer in PrayerCalculator.times(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude, on: day)
            where prayer.kind != .sunrise && prayer.date > Date() {
                let content = UNMutableNotificationContent()
                content.title = prayer.kind.title
                content.body = "It is time for \(prayer.kind.title)."
                content.sound = .default
                let comps = calendar.dateComponents([.year, .month, .day, .hour, .minute], from: prayer.date)
                let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
                try? await center.add(UNNotificationRequest(identifier: "azan-\(index)", content: content, trigger: trigger))
                index += 1
            }
        }
    }

    private func apply(_ response: AuthResponse) throws {
        guard response.success, let access = response.accessToken, let user = response.user else {
            throw APIError.message(response.message.isEmpty ? "Sign in failed." : response.message)
        }
        token = access
        self.user = user
        Keychain.write("access", access)
        if let data = try? JSONEncoder().encode(user) {
            UserDefaults.standard.set(data, forKey: "user")
        }
    }

    private func savePlace() {
        guard let location else { return }
        UserDefaults.standard.set(location.coordinate.latitude, forKey: "place.lat")
        UserDefaults.standard.set(location.coordinate.longitude, forKey: "place.lng")
        UserDefaults.standard.set(placeName, forKey: "place.name")
    }

    private func restorePlace() {
        let lat = UserDefaults.standard.double(forKey: "place.lat")
        let lng = UserDefaults.standard.double(forKey: "place.lng")
        guard lat != 0 || lng != 0 else { return }
        location = CLLocation(latitude: lat, longitude: lng)
        placeName = UserDefaults.standard.string(forKey: "place.name") ?? "Your location"
    }
}

final class Locator: NSObject, CLLocationManagerDelegate {
    var onUpdate: ((CLLocation, String?) -> Void)?
    var onError: ((String) -> Void)?
    private let manager = CLLocationManager()

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func request() {
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .denied, .restricted:
            onError?("Location is turned off for Daura. Allow location in Settings, then try again.")
        default:
            manager.requestLocation()
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        if manager.authorizationStatus == .authorizedWhenInUse || manager.authorizationStatus == .authorizedAlways {
            manager.requestLocation()
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let location = locations.last else { return }
        CLGeocoder().reverseGeocodeLocation(location) { [weak self] marks, _ in
            let name = marks?.first.flatMap { [$0.locality, $0.administrativeArea].compactMap { $0 }.joined(separator: ", ") }
            DispatchQueue.main.async { self?.onUpdate?(location, name?.isEmpty == false ? name : nil) }
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        DispatchQueue.main.async {
            self.onError?("Your location could not be found. Try again outdoors or with Wi-Fi on.")
        }
    }
}

enum Keychain {
    static func write(_ key: String, _ value: String) {
        delete(key)
        let data = Data(value.utf8)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: key,
            kSecValueData as String: data,
        ]
        SecItemAdd(query as CFDictionary, nil)
    }

    static func read(_ key: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: key,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess, let data = item as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    static func delete(_ key: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: key,
        ]
        SecItemDelete(query as CFDictionary)
    }
}
