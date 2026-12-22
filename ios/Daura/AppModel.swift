import Foundation
import CoreLocation
import Observation
import UserNotifications

@MainActor
@Observable
final class AppModel {
    var location: CLLocation?
    var placeName = "Your location"
    var locationError: String?
    /// Set when prayer reminders were asked for but notifications are turned off for Daura.
    var remindersBlocked = false
    var azanEnabled = UserDefaults.standard.bool(forKey: "azan")
    var qaidaPage = UserDefaults.standard.integer(forKey: "qaida-page")
    /// Set the first time the Qaida is opened (or if a page was already saved), so Today shows it only once begun.
    var qaidaStarted = UserDefaults.standard.bool(forKey: "qaida-started") || UserDefaults.standard.integer(forKey: "qaida-page") > 0

    private let locator = Locator()

    init() {
        QuranTranslation.keepToOffered()
        // Earlier versions had a sign-in; forget any that was saved.
        Keychain.delete("access")
        UserDefaults.standard.removeObject(forKey: "user")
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
        if ChildStore.closedOnChild {
            ChildStore.shared.select(nil)
            qaidaPage = QaidaLessonStore.shared.track.page ?? 1
            UserDefaults.standard.set(qaidaPage, forKey: "qaida-page")
        }
    }

    /// True when location is turned off for Daura, so only the Settings app can turn it on.
    var locationDenied: Bool { locator.denied }

    func locate() {
        locator.request()
    }

    func rememberQaida(_ page: Int) {
        qaidaPage = page
        UserDefaults.standard.set(page, forKey: "qaida-page")
        markQaidaStarted()
        QaidaLessonStore.shared.remember(page: page)
        WidgetSync.refresh()
    }

    /// The Qaida opens where the person now using the app left it.
    func showQaidaPageOfProfile() {
        qaidaPage = QaidaLessonStore.shared.track.page ?? (qaidaStarted ? 1 : 0)
        UserDefaults.standard.set(qaidaPage, forKey: "qaida-page")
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
                remindersBlocked = true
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

    private func savePlace() {
        guard let location else { return }
        UserDefaults.standard.set(location.coordinate.latitude, forKey: "place.lat")
        UserDefaults.standard.set(location.coordinate.longitude, forKey: "place.lng")
        UserDefaults.standard.set(placeName, forKey: "place.name")
        WidgetSync.refresh()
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

    var denied: Bool { manager.authorizationStatus == .denied || manager.authorizationStatus == .restricted }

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
        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            manager.requestLocation()
        case .denied, .restricted:
            // Say so at once, rather than leaving the prayer card waiting for a location that will not come.
            DispatchQueue.main.async {
                self.onError?("Location is turned off for Daura. Allow location in Settings, then try again.")
            }
        default:
            break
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
    static func delete(_ key: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrAccount as String: key,
        ]
        SecItemDelete(query as CFDictionary)
    }
}
