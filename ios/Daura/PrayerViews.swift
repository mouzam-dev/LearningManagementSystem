import Combine
import CoreLocation
import MapKit
import SwiftUI
import UIKit

extension PrayerKind {
    var symbol: String {
        switch self {
        case .fajr: "sun.haze.fill"
        case .sunrise: "sunrise.fill"
        case .dhuhr: "sun.max.fill"
        case .asr: "sun.min.fill"
        case .maghrib: "sunset.fill"
        case .isha: "moon.stars.fill"
        }
    }

    var tint: Color {
        switch self {
        case .fajr: .indigo
        case .sunrise: .orange
        case .dhuhr: .yellow
        case .asr: .orange
        case .maghrib: .pink
        case .isha: .purple
        }
    }
}

struct PrayerTimesView: View {
    @Environment(AppModel.self) private var model
    @State private var dayOffset = 0
    @State private var now = Date()

    private var day: Date { Calendar.current.date(byAdding: .day, value: dayOffset, to: Date()) ?? Date() }

    var body: some View {
        List {
            Section {
                NextPrayerCard(showsDay: false)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            }

            if let error = model.locationError {
                Section {
                    Label(error, systemImage: "location.slash")
                    Button("Try Again") { model.locate() }
                }
            }

            if let location = model.location {
                Section {
                    let rows = PrayerCalculator.times(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude, on: day)
                    let next = PrayerCalculator.next(after: now, latitude: location.coordinate.latitude, longitude: location.coordinate.longitude)
                    ForEach(rows) { row in
                            let isNext = dayOffset == 0 && row.kind == next.kind && Calendar.current.isDate(next.date, inSameDayAs: day)
                            HStack(spacing: 14) {
                                Image(systemName: row.kind.symbol)
                                    .symbolRenderingMode(.hierarchical)
                                    .foregroundStyle(row.kind.tint)
                                    .font(.title3)
                                    .frame(width: 30)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(row.kind.title)
                                        .font(.body.weight(isNext ? .bold : .medium))
                                        .foregroundStyle(row.kind == .sunrise ? .secondary : Palette.ink)
                                    if isNext {
                                        Text("Next").font(.caption.weight(.semibold)).foregroundStyle(Palette.green)
                                    }
                                }
                                Spacer()
                                Text(row.kind.arabic).arabicFont(size: 16, relativeTo: .subheadline).foregroundStyle(Palette.muted)
                                Text(row.date.formatted(date: .omitted, time: .shortened))
                                    .font(.body.weight(isNext ? .bold : .regular).monospacedDigit())
                                    .frame(minWidth: 76, alignment: .trailing)
                            }
                            .padding(.vertical, 4)
                            .listRowBackground(isNext ? Palette.green.opacity(0.14) : Palette.card)
                            .accessibilityElement(children: .combine)
                    }
                } header: {
                    HStack {
                        Button { dayOffset -= 1 } label: { Image(systemName: "chevron.left") }
                            .accessibilityLabel("Previous day")
                        Spacer()
                        VStack(spacing: 1) {
                            Text(dayOffset == 0 ? "Today" : day.formatted(.dateTime.weekday(.wide).day().month()))
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Palette.ink)
                            Text(PrayerCalculator.hijri(day)).font(.caption)
                        }
                        .textCase(nil)
                        .onTapGesture { dayOffset = 0 }
                        Spacer()
                        Button { dayOffset += 1 } label: { Image(systemName: "chevron.right") }
                            .accessibilityLabel("Next day")
                    }
                    .font(.body.weight(.semibold))
                    .padding(.bottom, 4)
                }

                Section {
                    Toggle(isOn: Binding(
                        get: { model.azanEnabled },
                        set: { value in Task { await model.setAzan(value) } }
                    )) {
                        FeatureRow(title: "Prayer reminders", subtitle: nil, symbol: "bell.badge.fill", tint: .red)
                    }
                    .tint(Palette.green)
                } footer: {
                    Text("A notification at each prayer time, even when Daura is closed.")
                }
            }

            Section("Prayer") {
                NavigationLink { QiblaView() } label: {
                    FeatureRow(title: "Qibla", subtitle: "Face the Kaaba", symbol: "location.north.line.fill", tint: Palette.green)
                }
                NavigationLink { MosquesView() } label: {
                    FeatureRow(title: "Mosques & Dawa centres", subtitle: "Nearby, with directions", symbol: "building.columns.fill", tint: .indigo)
                }
                NavigationLink { DuasView() } label: {
                    FeatureRow(title: "Duas", subtitle: "Daily supplications with meaning", symbol: "hands.and.sparkles.fill", tint: .teal)
                }
                NavigationLink { SalahView() } label: {
                    FeatureRow(title: "Learn Salah", subtitle: "The prayer step by step", symbol: "figure.stand", tint: .orange)
                }
            }

            Section {
                Button { model.locate() } label: {
                    Label("Update Location", systemImage: "location")
                }
            } footer: {
                Text("Umm al-Qura method, worked out on this iPhone from \(model.placeName). Your local mosque may differ by a few minutes.")
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Prayer")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) { ProfileButton() }
        }
        .onAppear { if model.location == nil { model.locate() } }
        .refreshable { model.locate() }
        .task {
            while !Task.isCancelled {
                now = Date()
                try? await Task.sleep(for: .seconds(30))
            }
        }
    }
}

struct QiblaView: View {
    @Environment(AppModel.self) private var model
    @StateObject private var compass = Compass()

    var body: some View {
        VStack(spacing: 24) {
            if let error = model.locationError, model.location == nil {
                ContentUnavailableView {
                    Label("Location needed", systemImage: "location.slash")
                } description: {
                    Text(error)
                } actions: {
                    Button("Try Again") { model.locate() }.buttonStyle(.borderedProminent)
                }
            } else if let location = model.location {
                let bearing = Geo.qibla(lat: location.coordinate.latitude, lng: location.coordinate.longitude)
                let heading = compass.heading
                let turn = ((bearing - heading + 540).truncatingRemainder(dividingBy: 360)) - 180
                let aligned = abs(turn) < 5

                Spacer()
                QiblaDial(bearing: bearing, heading: heading, aligned: aligned)
                    .frame(width: 300, height: 300)
                    .sensoryFeedback(.success, trigger: aligned) { _, new in new }

                VStack(spacing: 6) {
                    Text(aligned ? "You are facing the Qibla" : (turn > 0 ? "Turn right" : "Turn left"))
                        .font(.title2.weight(.bold))
                        .foregroundStyle(aligned ? Palette.green : Palette.ink)
                        .contentTransition(.opacity)
                        .animation(.default, value: aligned)
                    if !aligned {
                        Text("\(Int(abs(turn).rounded()))° \(turn > 0 ? "to the right" : "to the left")")
                            .font(.headline.monospacedDigit())
                            .foregroundStyle(Palette.muted)
                    }
                }
                .accessibilityElement(children: .combine)
                Spacer()

                HStack(spacing: 0) {
                    stat("Qibla", String(format: "%.0f°", bearing))
                    Divider().frame(height: 36)
                    stat("Heading", String(format: "%.0f°", heading))
                    Divider().frame(height: 36)
                    stat("Kaaba", String(format: "%.0f km", Geo.distanceKm(location.coordinate.latitude, location.coordinate.longitude, Geo.kaaba.lat, Geo.kaaba.lng)))
                }
                .card(padding: 14)
                Text("Hold your iPhone flat, away from metal and magnets.")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            } else {
                LoadingState(text: "Finding your location…")
            }
        }
        .padding()
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .dauraScreen()
        .navigationTitle("Qibla")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            if model.location == nil { model.locate() }
            compass.start()
        }
        .onDisappear { compass.stop() }
    }

    private func stat(_ title: String, _ value: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.headline.monospacedDigit()).foregroundStyle(Palette.ink)
            Text(title).font(.caption).foregroundStyle(Palette.muted)
        }
        .frame(maxWidth: .infinity)
    }
}

/// A small Kaaba: a black block with a gold band.
private struct KaabaGlyph: View {
    var highlighted: Bool

    var body: some View {
        RoundedRectangle(cornerRadius: 4, style: .continuous)
            .fill(Color(white: 0.1))
            .frame(width: 26, height: 26)
            .overlay(alignment: .top) {
                Rectangle().fill(Palette.gold).frame(height: 4).padding(.top, 6)
            }
            .overlay(
                RoundedRectangle(cornerRadius: 4, style: .continuous)
                    .strokeBorder(highlighted ? Palette.green : .clear, lineWidth: 2)
                    .padding(-3)
            )
    }
}

/// A compass card that turns with the phone. North and the Kaaba sit on the card; the arrow at the top is where the phone points.
private struct QiblaDial: View {
    let bearing: Double
    let heading: Double
    let aligned: Bool

    var body: some View {
        ZStack {
            Circle().fill(Palette.card)
                .shadow(color: .black.opacity(0.08), radius: 16, y: 6)
            Circle().strokeBorder(aligned ? Palette.green : Palette.line, lineWidth: aligned ? 4 : 1.5)

            ZStack {
                ForEach(0..<72) { tick in
                    Rectangle()
                        .fill(tick % 18 == 0 ? Palette.ink : Color.secondary.opacity(0.5))
                        .frame(width: tick % 6 == 0 ? 2 : 1, height: tick % 6 == 0 ? 12 : 6)
                        .offset(y: -132)
                        .rotationEffect(.degrees(Double(tick) * 5))
                }
                ForEach(Array(["N", "E", "S", "W"].enumerated()), id: \.offset) { index, letter in
                    Text(letter)
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(letter == "N" ? .red : .secondary)
                        .rotationEffect(.degrees(-Double(index) * 90 + heading))
                        .offset(y: -108)
                        .rotationEffect(.degrees(Double(index) * 90))
                }
                // The Kaaba on the card, at the Qibla bearing.
                VStack(spacing: 4) {
                    KaabaGlyph(highlighted: aligned)
                        .rotationEffect(.degrees(-bearing + heading))
                    Rectangle()
                        .fill(LinearGradient(colors: [(aligned ? Palette.green : Palette.gold), .clear], startPoint: .top, endPoint: .bottom))
                        .frame(width: 3, height: 44)
                }
                .offset(y: -42)
                .rotationEffect(.degrees(bearing))
            }
            .rotationEffect(.degrees(-heading))

            // Where the phone points.
            Image(systemName: "arrowtriangle.up.fill")
                .font(.system(size: 18))
                .foregroundStyle(aligned ? Palette.green : Palette.ink)
                .offset(y: -162)
            Circle().fill(Palette.ink).frame(width: 10, height: 10)
        }
        .accessibilityHidden(true)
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
    @State private var query = ""
    private let duas: [Dua] = Bundle.main.decode("duas.json")
    private let categories = ["Morning & evening", "After salah", "Mosque", "Home", "Food", "Travel", "Sleep", "Knowledge", "From the Qur'an"]

    private var shown: [Dua] {
        duas.filter { dua in
            (category == nil || dua.category == category)
                && (query.isEmpty || dua.title.localizedCaseInsensitiveContains(query) || dua.meaning.localizedCaseInsensitiveContains(query))
        }
    }

    var body: some View {
        List {
            ForEach(shown) { dua in
                VStack(alignment: .leading, spacing: 12) {
                    HStack(alignment: .firstTextBaseline) {
                        Text(dua.title).font(.headline)
                        Spacer()
                        if let times = dua.times { Badge(text: times, tint: Palette.goldDeep) }
                    }
                    ArabicVerseText(dua.arabic, size: 24, relativeTo: .title2)
                    Text(dua.translit).font(.subheadline).italic().foregroundStyle(Palette.muted)
                    Text(dua.meaning).font(.body)
                    Text(dua.source).font(.caption).foregroundStyle(Color(uiColor: .tertiaryLabel))
                }
                .padding(.vertical, 8)
                .textSelection(.enabled)
                .contextMenu {
                    Button {
                        UIPasteboard.general.string = "\(dua.arabic)\n\(dua.meaning)"
                    } label: { Label("Copy", systemImage: "doc.on.doc") }
                    ShareLink(item: "\(dua.title)\n\n\(dua.arabic)\n\n\(dua.meaning)\n— \(dua.source)") {
                        Label("Share", systemImage: "square.and.arrow.up")
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Duas")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search duas")
        .safeAreaInset(edge: .top, spacing: 0) {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    chip("All", selected: category == nil) { category = nil }
                    ForEach(categories, id: \.self) { item in
                        chip(item, selected: category == item) { category = item }
                    }
                }
                .padding(.horizontal)
                .padding(.vertical, 8)
            }
            .background(Palette.canvas.opacity(0.95))
        }
        .overlay {
            if shown.isEmpty { ContentUnavailableView.search(text: query) }
        }
        .sensoryFeedback(.selection, trigger: category)
    }

    private func chip(_ title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(selected ? AnyShapeStyle(Palette.green) : AnyShapeStyle(Palette.card), in: Capsule())
                .overlay(Capsule().strokeBorder(selected ? .clear : Palette.line))
                .foregroundStyle(selected ? .white : Palette.ink)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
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
    @State private var camera: MapCameraPosition = .userLocation(fallback: .automatic)

    var body: some View {
        List {
            Section {
                Map(position: $camera) {
                    UserAnnotation()
                    ForEach(mosques.prefix(40)) { mosque in
                        Marker(mosque.name, systemImage: "building.columns.fill", coordinate: CLLocationCoordinate2D(latitude: mosque.lat, longitude: mosque.lng))
                            .tint(Palette.green)
                    }
                    ForEach(dawa) { place in
                        Marker(place.name, systemImage: "book.fill", coordinate: CLLocationCoordinate2D(latitude: place.lat, longitude: place.lng))
                            .tint(Palette.gold)
                    }
                }
                .frame(height: 240)
                .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
            }

            if let error {
                Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(Palette.muted) }
            }

            Section("Mosques") {
                if mosques.isEmpty && !loading && error == nil {
                    Text("No mosques found within 8 km.").foregroundStyle(Palette.muted)
                }
                ForEach(mosques) { mosque in
                    placeRow(name: mosque.name, detail: distance(mosque.km), symbol: "building.columns.fill", tint: Palette.green) {
                        openMaps(name: mosque.name, lat: mosque.lat, lng: mosque.lng)
                    }
                }
            }
            Section("Dawa centres") {
                if dawa.isEmpty {
                    Text("No Dawa centres found for this area.").foregroundStyle(Palette.muted)
                }
                ForEach(dawa) { place in
                    placeRow(name: place.name, detail: place.address, symbol: "book.fill", tint: Palette.gold) {
                        openMaps(name: place.name, lat: place.lat, lng: place.lng)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Mosques & Dawa")
        .navigationBarTitleDisplayMode(.inline)
        .overlay { if loading && mosques.isEmpty { ProgressView() } }
        .task { await load() }
        .refreshable { await load() }
    }

    private func placeRow(name: String, detail: String, symbol: String, tint: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                IconTile(symbol: symbol, tint: tint, size: 32)
                VStack(alignment: .leading, spacing: 2) {
                    Text(name).foregroundStyle(Palette.ink)
                    Text(detail).font(.footnote).foregroundStyle(Palette.muted)
                }
                Spacer()
                Image(systemName: "arrow.triangle.turn.up.right.circle.fill")
                    .font(.title2)
                    .foregroundStyle(tint)
            }
        }
        .accessibilityHint("Opens directions in Maps")
    }

    private func distance(_ km: Double) -> String {
        Measurement(value: km, unit: UnitLength.kilometers).formatted(.measurement(width: .abbreviated, usage: .road, numberFormatStyle: .number.precision(.fractionLength(1))))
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
        List {
            Section {
                ForEach(Array(book.chapters.enumerated()), id: \.element.id) { index, chapter in
                    NavigationLink {
                        SalahChapterView(chapter: chapter, pages: book.pages)
                    } label: {
                        HStack(spacing: 14) {
                            Text("\(index + 1)")
                                .font(.subheadline.weight(.bold).monospacedDigit())
                                .foregroundStyle(.white)
                                .frame(width: 30, height: 30)
                                .background(Color.orange.gradient, in: Circle())
                            VStack(alignment: .leading, spacing: 2) {
                                Text(chapter.roman).font(.body.weight(.medium))
                                Text(chapter.ur).font(.subheadline).urdu().foregroundStyle(Palette.muted)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            } footer: {
                Text("Learn the prayer step by step, with pictures for each position.")
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Learn Salah")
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
                        .textSelection(.enabled)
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
            Text(block.ur ?? "")
                .font(.title3.weight(.bold))
                .foregroundStyle(Palette.ink)
                .padding(.top, 8)
                .accessibilityAddTraits(.isHeader)
        case "arabic":
            VStack(alignment: .leading, spacing: 8) {
                ArabicVerseText(block.ar ?? "", size: 24, relativeTo: .title2)
                if let roman = block.roman { Text(roman).font(.subheadline).italic().foregroundStyle(Palette.muted) }
                if let ur = block.ur { Text(ur).font(.subheadline) }
            }
            .card(padding: 16, radius: 18)
        case "image":
            if let name = block.file, let image = salahImage(name) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .accessibilityHidden(true)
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
