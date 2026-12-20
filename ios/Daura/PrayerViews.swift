import Combine
import CoreLocation
import MapKit
import SwiftUI
import UIKit

struct PrayerHubView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                NavigationLink { QiblaView() } label: {
                    HeroCard {
                        Label("Qibla direction", systemImage: "location.north.line")
                            .font(.title3.weight(.bold))
                        Text("Point your phone to face the Kaaba")
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.8))
                    }
                }
                hub("Prayer times", "Today's times where you are, Umm al-Qura", PrayerTimesView())
                hub("Mosques & Dawa centres", "Nearby, with directions", MosquesView())
                hub("Duas", "Daily supplications with meaning", DuasView())
                hub("Salah", "Learn the prayer step by step", SalahView())
            }
            .padding()
        }
        .dauraScreen()
        .navigationTitle("Prayer")
    }

    private func hub<V: View>(_ title: String, _ text: String, _ destination: V) -> some View {
        NavigationLink { destination } label: {
            HStack {
                VStack(alignment: .leading) {
                    Text(title).font(.headline).foregroundStyle(Palette.ink)
                    Text(text).font(.caption).foregroundStyle(Palette.muted)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Palette.muted)
            }
            .padding()
            .background(Palette.card)
            .clipShape(RoundedRectangle(cornerRadius: 16))
        }
    }
}

struct PrayerTimesView: View {
    @Environment(AppModel.self) private var model
    @State private var now = Date()
    private let timer = Timer.publish(every: 1, on: .main, in: .common).autoconnect()

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HeroCard {
                    Text("\(PrayerCalculator.hijri(now)) · \(now.formatted(.dateTime.weekday(.wide).day().month(.wide)))")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.85))
                    if let location = model.location {
                        let next = PrayerCalculator.next(after: now, latitude: location.coordinate.latitude, longitude: location.coordinate.longitude)
                        Text("Next: \(next.kind.title) at \(next.date.formatted(date: .omitted, time: .shortened))")
                            .padding(.top, 8)
                        Text(countdown(to: next.date))
                            .font(.system(size: 36, weight: .bold, design: .rounded))
                            .monospacedDigit()
                    } else {
                        Text("Finding your location…").padding(.top, 8)
                    }
                    Text(model.placeName).font(.caption).padding(.top, 6)
                }

                if let error = model.locationError {
                    Text(error).font(.subheadline)
                    Button("Try again") { model.locate() }.buttonStyle(.borderedProminent)
                }

                if let location = model.location {
                    let rows = PrayerCalculator.times(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude, on: now)
                    let next = PrayerCalculator.next(after: now, latitude: location.coordinate.latitude, longitude: location.coordinate.longitude)
                    VStack(spacing: 0) {
                        ForEach(rows) { row in
                            HStack {
                                Text(row.kind.title)
                                    .font(.headline)
                                    .foregroundStyle(row.kind == .sunrise ? Palette.muted : Palette.ink)
                                Spacer()
                                Text(row.kind.arabic).foregroundStyle(Palette.muted)
                                Text(row.date.formatted(date: .omitted, time: .shortened))
                                    .font(.headline.monospacedDigit())
                                    .frame(width: 84, alignment: .trailing)
                            }
                            .padding()
                            .background(row.kind == next.kind ? Palette.gold.opacity(0.12) : Color.clear)
                            Divider()
                        }
                    }
                    .background(Palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 16))

                    Toggle(isOn: Binding(
                        get: { model.azanEnabled },
                        set: { value in Task { await model.setAzan(value) } }
                    )) {
                        VStack(alignment: .leading) {
                            Text("Prayer reminder").font(.headline)
                            Text("A notification at each prayer, even when the app is closed.")
                                .font(.caption)
                                .foregroundStyle(Palette.muted)
                        }
                    }
                    .padding()
                    .background(Palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 16))

                    Text("Umm al-Qura method, worked out from your location. Your local mosque may differ by a few minutes.")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                    Button("Update location") { model.locate() }
                }
            }
            .padding()
        }
        .dauraScreen()
        .navigationTitle("Prayer times")
        .onAppear { if model.location == nil { model.locate() } }
        .onReceive(timer) { now = $0 }
    }

    private func countdown(to date: Date) -> String {
        let seconds = max(0, Int(date.timeIntervalSince(now)))
        return String(format: "%d:%02d:%02d", seconds / 3600, (seconds % 3600) / 60, seconds % 60)
    }
}

struct QiblaView: View {
    @Environment(AppModel.self) private var model
    @StateObject private var compass = Compass()

    var body: some View {
        VStack(spacing: 18) {
            if let error = model.locationError, model.location == nil {
                Text(error)
                Button("Try again") { model.locate() }.buttonStyle(.borderedProminent)
            } else if let location = model.location {
                let bearing = Geo.qibla(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
                let heading = compass.heading
                let turn = ((bearing - heading + 540).truncatingRemainder(dividingBy: 360)) - 180
                ZStack {
                    Circle().stroke(Palette.line, lineWidth: 2).frame(width: 260, height: 260)
                    Circle().fill(Palette.gold.opacity(0.08)).frame(width: 200, height: 200)
                    Image(systemName: "location.north.fill")
                        .font(.system(size: 54))
                        .foregroundStyle(abs(turn) < 8 ? Palette.green : Palette.goldDeep)
                        .rotationEffect(.degrees(bearing - heading))
                    Text("N")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(.red)
                        .offset(y: -118)
                        .rotationEffect(.degrees(-heading))
                        .rotationEffect(.degrees(heading))
                }
                .rotationEffect(.degrees(-heading))
                Text(abs(turn) < 8 ? "You are facing the Qibla" : (turn > 0 ? "Turn right" : "Turn left"))
                    .font(.title3.weight(.semibold))
                Text(String(format: "Qibla %.0f° · heading %.0f°", bearing, heading))
                    .foregroundStyle(Palette.muted)
                Text(String(format: "%.0f km to the Kaaba", Geo.distanceKm(location.coordinate.latitude, location.coordinate.longitude, Geo.kaaba.lat, Geo.kaaba.lng)))
                    .font(.caption)
                    .foregroundStyle(Palette.muted)
            } else {
                ProgressView("Finding your location…")
            }
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .dauraScreen()
        .navigationTitle("Qibla")
        .onAppear {
            if model.location == nil { model.locate() }
            compass.start()
        }
        .onDisappear { compass.stop() }
    }
}

final class Compass: NSObject, ObservableObject, CLLocationManagerDelegate {
    @Published var heading: Double = 0
    private let manager = CLLocationManager()

    override init() {
        super.init()
        manager.delegate = self
        manager.headingFilter = 1
    }

    func start() { manager.startUpdatingHeading() }
    func stop() { manager.stopUpdatingHeading() }

    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        let value = newHeading.trueHeading >= 0 ? newHeading.trueHeading : newHeading.magneticHeading
        DispatchQueue.main.async { self.heading = value }
    }
}

struct DuasView: View {
    @State private var category: String?
    private let duas: [Dua] = Bundle.main.decode("duas.json")
    private let categories = ["Morning & evening", "After salah", "Mosque", "Home", "Food", "Travel", "Sleep", "Knowledge", "From the Qur'an"]

    var body: some View {
        List {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack {
                    chip("All", selected: category == nil) { category = nil }
                    ForEach(categories, id: \.self) { item in
                        chip(item, selected: category == item) { category = item }
                    }
                }
            }
            .listRowInsets(EdgeInsets())
            .listRowBackground(Color.clear)
            ForEach(duas.filter { category == nil || $0.category == category }) { dua in
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text(dua.title).font(.headline)
                        Spacer()
                        if let times = dua.times { Text(times).font(.caption).foregroundStyle(Palette.goldDeep) }
                    }
                    Text(dua.arabic)
                        .font(.title3)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .multilineTextAlignment(.trailing)
                    Text(dua.translit).font(.subheadline).italic().foregroundStyle(Palette.muted)
                    Text(dua.meaning)
                    Text(dua.source).font(.caption).foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 6)
            }
        }
        .navigationTitle("Duas")
    }

    private func chip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(selected ? Palette.gold : Palette.card)
                .foregroundStyle(selected ? .white : Palette.ink)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }
}

struct Dua: Decodable, Identifiable {
    var title: String
    var category: String
    var arabic: String
    var translit: String
    var meaning: String
    var source: String
    var times: String?
    var id: String { title }
}

struct MosquesView: View {
    @Environment(AppModel.self) private var model
    @State private var mosques: [MosquePin] = []
    @State private var dawa: [DawaPlace] = []
    @State private var error: String?
    @State private var loading = false

    var body: some View {
        List {
            if let error { Text(error).foregroundStyle(.red) }
            Section("Mosques") {
                ForEach(mosques) { mosque in
                    Button {
                        openMaps(name: mosque.name, lat: mosque.lat, lng: mosque.lng)
                    } label: {
                        VStack(alignment: .leading) {
                            Text(mosque.name).foregroundStyle(Palette.ink)
                            Text(String(format: "%.1f km", mosque.km)).font(.caption).foregroundStyle(Palette.muted)
                        }
                    }
                }
            }
            Section("Dawa centres") {
                if dawa.isEmpty {
                    Text("No Dawa centres were returned for this area.").foregroundStyle(Palette.muted)
                }
                ForEach(dawa) { place in
                    Button {
                        openMaps(name: place.name, lat: place.lat, lng: place.lng)
                    } label: {
                        VStack(alignment: .leading) {
                            Text(place.name).foregroundStyle(Palette.ink)
                            Text(place.address).font(.caption).foregroundStyle(Palette.muted)
                        }
                    }
                }
            }
        }
        .navigationTitle("Mosques & Dawa")
        .overlay { if loading { ProgressView() } }
        .task { await load() }
        .refreshable { await load() }
    }

    private func load() async {
        if model.location == nil { model.locate() }
        guard let location = model.location else {
            error = "Allow location to find nearby mosques."
            return
        }
        loading = true
        defer { loading = false }
        do {
            mosques = try await MosqueSearch.nearby(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
            dawa = (try? await APIClient().get(API.url("places/dawa", query: [
                "lat": String(location.coordinate.latitude),
                "lng": String(location.coordinate.longitude),
            ]))) ?? []
            error = nil
        } catch {
            self.error = "Nearby mosques could not be loaded. Try again in a moment."
        }
    }

    private func openMaps(name: String, lat: Double, lng: Double) {
        let item = MKMapItem(placemark: MKPlacemark(coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng)))
        item.name = name
        item.openInMaps()
    }
}

struct MosquePin: Identifiable {
    var id: String
    var name: String
    var lat: Double
    var lng: Double
    var km: Double
}

enum MosqueSearch {
    static func nearby(lat: Double, lng: Double) async throws -> [MosquePin] {
        let query = "[out:json][timeout:20];nwr[\"amenity\"=\"place_of_worship\"][\"religion\"=\"muslim\"](around:8000,\(lat),\(lng));out center 60;"
        let servers = [
            "https://overpass-api.de/api/interpreter",
            "https://overpass.private.coffee/api/interpreter",
        ]
        var lastError: Error = APIError.message("No mosque search answered.")
        for server in servers {
            do {
                var request = URLRequest(url: URL(string: server)!)
                request.httpMethod = "POST"
                request.timeoutInterval = 12
                request.httpBody = "data=\(query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query)".data(using: .utf8)
                request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
                let (data, _) = try await URLSession.shared.data(for: request)
                let decoded = try JSONDecoder().decode(Overpass.self, from: data)
                return decoded.elements.compactMap { element in
                    let pointLat = element.center?.lat ?? element.lat
                    let pointLng = element.center?.lon ?? element.lon
                    guard let pointLat, let pointLng else { return nil }
                    let name = element.tags?["name:en"] ?? element.tags?["name"] ?? "Mosque"
                    return MosquePin(
                        id: "\(element.type)/\(element.id)",
                        name: name,
                        lat: pointLat,
                        lng: pointLng,
                        km: Geo.distanceKm(lat, lng, pointLat, pointLng)
                    )
                }
                .sorted { $0.km < $1.km }
            } catch {
                lastError = error
            }
        }
        throw lastError
    }
}

private struct Overpass: Decodable {
    var elements: [Element]
    struct Element: Decodable {
        var type: String
        var id: Int
        var lat: Double?
        var lon: Double?
        var center: Center?
        var tags: [String: String]?
    }
    struct Center: Decodable {
        var lat: Double
        var lon: Double
    }
}

struct SalahView: View {
    private let book: SalahBook = Bundle.main.decode("salah.json")

    var body: some View {
        List(book.chapters) { chapter in
            NavigationLink {
                SalahChapterView(chapter: chapter, pages: book.pages)
            } label: {
                VStack(alignment: .leading) {
                    Text(chapter.roman).font(.headline)
                    Text(chapter.ur).foregroundStyle(Palette.muted)
                }
            }
        }
        .navigationTitle("Salah")
    }
}

struct SalahChapterView: View {
    let chapter: SalahChapter
    let pages: [String: SalahPage]

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                ForEach(chapter.pages.start...chapter.pages.end, id: \.self) { number in
                    if let page = pages[String(number)] {
                        ForEach(Array(page.roman.enumerated()), id: \.offset) { _, block in
                            SalahBlockView(block: block)
                        }
                    }
                }
            }
            .padding()
        }
        .dauraScreen()
        .navigationTitle(chapter.roman)
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct SalahBlockView: View {
    let block: SalahBlock

    var body: some View {
        switch block.t {
        case "title", "heading":
            Text(block.ur ?? "").font(.title3.weight(.bold)).foregroundStyle(Palette.ink)
        case "arabic":
            VStack(alignment: .trailing, spacing: 4) {
                Text(block.ar ?? "").font(.title3).frame(maxWidth: .infinity, alignment: .trailing)
                if let roman = block.roman { Text(roman).font(.subheadline).italic().foregroundStyle(Palette.muted) }
                if let ur = block.ur { Text(ur).font(.subheadline) }
            }
        case "image":
            if let name = block.file, let image = salahImage(name) {
                Image(uiImage: image).resizable().scaledToFit().clipShape(RoundedRectangle(cornerRadius: 12))
            }
        default:
            Text(plain(block.ur ?? "")).foregroundStyle(Palette.ink)
        }
    }

    private func plain(_ text: String) -> String {
        text.replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
    }

    private func salahImage(_ file: String) -> UIImage? {
        let base = (file as NSString).deletingPathExtension
        let url = Bundle.main.url(forResource: base, withExtension: "jpg", subdirectory: "salah")
            ?? Bundle.main.url(forResource: base, withExtension: "jpg")
        guard let url else { return nil }
        return UIImage(contentsOfFile: url.path)
    }
}

struct SalahBook: Decodable {
    var chapters: [SalahChapter]
    var pages: [String: SalahPage]
}

struct SalahChapter: Decodable, Identifiable {
    var id: Int
    var ur: String
    var roman: String
    var pages: Pages
    struct Pages: Decodable {
        var start: Int
        var end: Int
        init(from decoder: Decoder) throws {
            var container = try decoder.unkeyedContainer()
            start = try container.decode(Int.self)
            end = try container.decode(Int.self)
        }
    }
}

extension SalahChapter.Pages {
    // pages is decoded as a pair; expose 0 and 1 through a tuple-like helper
}

struct SalahPage: Decodable {
    var roman: [SalahBlock]
}

struct SalahBlock: Decodable {
    var t: String
    var ur: String?
    var ar: String?
    var roman: String?
    var file: String?
}

extension Bundle {
    func decode<T: Decodable>(_ name: String) -> T {
        let url = self.url(forResource: name, withExtension: nil)
            ?? self.url(forResource: (name as NSString).deletingPathExtension, withExtension: (name as NSString).pathExtension)
        guard let url, let data = try? Data(contentsOf: url), let value = try? JSONDecoder().decode(T.self, from: data) else {
            preconditionFailure("Missing \(name)")
        }
        return value
    }
}
