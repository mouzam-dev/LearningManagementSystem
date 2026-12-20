import SwiftUI

enum Appearance: String, CaseIterable, Identifiable {
    case system, light, dark

    var id: String { rawValue }

    var title: String {
        switch self {
        case .system: "System"
        case .light: "Light"
        case .dark: "Dark"
        }
    }

    /// Set on the windows, not with preferredColorScheme: a sheet that is already open, like Settings, ignores that.
    @MainActor func apply() {
        let style: UIUserInterfaceStyle = switch self {
        case .system: .unspecified
        case .light: .light
        case .dark: .dark
        }
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes {
            for window in scene.windows { window.overrideUserInterfaceStyle = style }
        }
    }
}

struct SettingsView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue
    @State private var updateMessage: String?
    @State private var checking = false
    @State private var showUpdate = false
    @State private var showAccount = false
    /// Off where Settings is a page of its own (the iPad sidebar) rather than a sheet.
    var showsDone = true

    private var versionText: String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.0"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
        return "\(version) (\(build))"
    }

    var body: some View {
        Form {
            Section {
                Button { showAccount = true } label: {
                    HStack(spacing: 14) {
                        if let user = model.user {
                            Text(String(user.firstName.prefix(1)) + String(user.lastName.prefix(1)))
                                .font(.headline)
                                .foregroundStyle(.white)
                                .frame(width: 48, height: 48)
                                .background(Palette.green.gradient, in: Circle())
                            VStack(alignment: .leading, spacing: 2) {
                                Text("\(user.firstName) \(user.lastName)").font(.headline).foregroundStyle(Palette.ink)
                                Text(user.email).font(.subheadline).foregroundStyle(Palette.muted)
                            }
                        } else {
                            Image(systemName: "person.crop.circle.fill")
                                .font(.system(size: 46))
                                .foregroundStyle(Palette.muted)
                            VStack(alignment: .leading, spacing: 2) {
                                Text("School Account").font(.headline).foregroundStyle(Palette.ink)
                                Text("Optional, for courses and Learn Arabic").font(.subheadline).foregroundStyle(Palette.muted)
                            }
                        }
                        Spacer()
                        Chevron()
                    }
                    .padding(.vertical, 4)
                }
            }

            Section("Appearance") {
                Picker("Theme", selection: $appearance) {
                    ForEach(Appearance.allCases) { option in
                        Text(option.title).tag(option.rawValue)
                    }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
            }

            Section("Qur'an") {
                NavigationLink {
                    ArabicFontPicker()
                } label: {
                    LabeledContent("Arabic Font", value: ArabicFont.resolve(arabicFont).title)
                }
                NavigationLink {
                    OfflineRecitationsView()
                } label: {
                    Label("Offline Recitations", systemImage: "arrow.down.circle")
                }
            }

            Section {
                Toggle(isOn: Binding(
                    get: { model.azanEnabled },
                    set: { value in Task { await model.setAzan(value) } }
                )) {
                    FeatureRow(title: "Prayer Reminders", subtitle: nil, symbol: "bell.badge.fill", tint: .red)
                }
                .tint(Palette.green)
                Button { model.locate() } label: {
                    HStack {
                        FeatureRow(title: "Location", subtitle: nil, symbol: "location.fill", tint: .blue)
                        Spacer()
                        Text(model.placeName).foregroundStyle(Palette.muted).lineLimit(1)
                    }
                }
                .accessibilityHint("Updates your location for prayer times")
            } header: {
                Text("Prayer")
            } footer: {
                Text("Tap Location to update it for prayer times and the Qibla.")
            }

            Section("About") {
                NavigationLink { WhatsNewView() } label: {
                    FeatureRow(title: "What’s New", subtitle: nil, symbol: "sparkles", tint: .orange)
                }
                NavigationLink { PrivacyView() } label: {
                    FeatureRow(title: "Privacy", subtitle: nil, symbol: "hand.raised.fill", tint: .blue)
                }
                NavigationLink { TermsView() } label: {
                    FeatureRow(title: "Terms of Service", subtitle: nil, symbol: "doc.text.fill", tint: .gray)
                }
                NavigationLink { LicensesView() } label: {
                    FeatureRow(title: "Licenses", subtitle: nil, symbol: "text.book.closed.fill", tint: .brown)
                }
                Button {
                    Task { await checkForUpdates() }
                } label: {
                    HStack {
                        FeatureRow(title: "Check for Updates", subtitle: nil, symbol: "arrow.down.circle.fill", tint: Palette.green)
                        Spacer()
                        if checking { ProgressView() }
                    }
                }
                .disabled(checking)
            }

            Section {
                VStack(spacing: 4) {
                    Text("Daura").font(.footnote.weight(.semibold))
                    Text("Version \(versionText)").font(.footnote)
                    Text("Daura-e-Ilmiyah Shariyah").font(.caption)
                }
                .foregroundStyle(Palette.muted)
                .frame(maxWidth: .infinity)
                .listRowBackground(Color.clear)
            }
        }
        .dauraScreen()
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if showsDone {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .sheet(isPresented: $showAccount) { AccountView() }
        .alert("Check for Updates", isPresented: $showUpdate) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(updateMessage ?? "")
        }
    }

    private func checkForUpdates() async {
        checking = true
        defer {
            checking = false
            showUpdate = updateMessage != nil
        }
        let current = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.0"
        guard let url = URL(string: "https://itunes.apple.com/lookup?bundleId=com.mujassir.daura") else {
            updateMessage = "Could not check for updates."
            return
        }
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            let lookup = try JSONDecoder().decode(StoreLookup.self, from: data)
            guard let listing = lookup.results.first else {
                updateMessage = "Daura \(current) is not on the App Store yet, so there is no update to install."
                return
            }
            if listing.version.compare(current, options: .numeric) == .orderedDescending {
                updateMessage = "Version \(listing.version) is available on the App Store. You have \(current)."
            } else {
                updateMessage = "You are up to date. Daura \(current) is the latest version."
            }
        } catch {
            updateMessage = "Could not check for updates. \(error.localizedDescription)"
        }
    }
}

private struct StoreLookup: Decodable {
    var results: [StoreListing]
}

private struct StoreListing: Decodable {
    var version: String
}

struct WhatsNewView: View {
    var body: some View {
        List {
            Section("Version 1.0.0") {
                whatsNew("A fresh design", "A Today screen with the next prayer, and a cleaner look on every screen.", "sparkles", .orange)
                whatsNew("Recite without an account", "Nazra Quran and Practice Hifz work without signing in.", "mic.fill", .red)
                whatsNew("Noorani Qaida", "Tap a letter to hear it. The recitation keeps going until you press Stop.", "textformat", Palette.gold)
                whatsNew("Qibla compass", "A compass card with the Kaaba marked, and a tap when you face it.", "location.north.line.fill", Palette.green)
                whatsNew("Appearance", "Choose System, Light or Dark in Settings.", "circle.lefthalf.filled", .gray)
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("What’s New")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func whatsNew(_ title: String, _ text: String, _ symbol: String, _ tint: Color) -> some View {
        FeatureRow(title: title, subtitle: text, symbol: symbol, tint: tint)
            .padding(.vertical, 4)
    }
}

struct PrivacyView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Daura keeps the information it needs to teach and to show prayer times.")
                Text("If you sign in, your name, email, and course activity are sent to Daura-e-Ilmiyah Shariyah at duare-shariye.fly.dev so your account and courses can work.")
                Text("Location is used for prayer times, the Qibla, and nearby mosques. The microphone and speech recognition are used when you recite or use live translate. You can turn those permissions off in iPhone Settings.")
                Text("Appearance, the last Qaida page, and the azan choice stay on this iPhone.")
                Text("Qur’an text and audio come from Quran.com. Mosque search uses the device location you allow.")
                Text("Daura does not sell your information.")
            }
            .foregroundStyle(Palette.ink)
            .padding()
        }
        .dauraScreen()
        .navigationTitle("Privacy")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct TermsView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Text("Daura is for learning the Qur’an, Arabic, and the prayer. Use it for your own study.")
                Text("An account is optional for the public library. Course features need a signed-in account that the school has approved.")
                Text("Lesson text, recordings, and certificates belong to their owners. Do not copy or share course material beyond your own study.")
                Text("Prayer times, the Qibla, and translations are aids. Check them against a reliable local source when the result matters.")
                Text("The app is provided as it is. Features can change as Daura is updated.")
            }
            .foregroundStyle(Palette.ink)
            .padding()
        }
        .dauraScreen()
        .navigationTitle("Terms of Service")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Every Arabic font this iPhone can show, each previewed with the Bismillah.
struct ArabicFontPicker: View {
    @AppStorage(ArabicFont.storageKey) private var choice = ArabicFont.standard.rawValue

    var body: some View {
        List {
            Section {
                ForEach(ArabicFont.available) { face in
                    Button {
                        choice = face.rawValue
                    } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(face.title).font(.headline).foregroundStyle(Palette.ink)
                                    Text(face.detail).font(.footnote).foregroundStyle(Palette.muted)
                                }
                                Spacer()
                                if ArabicFont.resolve(choice) == face {
                                    Image(systemName: "checkmark").font(.headline).foregroundStyle(Palette.green)
                                }
                            }
                            Text(face.bismillah)
                                .font(face.font(size: 28))
                                .foregroundStyle(Palette.ink)
                                .frame(maxWidth: .infinity, alignment: .trailing)
                                .padding(.vertical, 4)
                        }
                        .padding(.vertical, 4)
                    }
                    .sensoryFeedback(.selection, trigger: choice)
                }
            } footer: {
                Text("Used for all Arabic text in the app. The 15- and 16-line mushafs always use Indo-Pak, as in print.")
            }
        }
        .navigationTitle("Arabic Font")
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// The licences of the speech model and the Qur'an font, which ask to be shown with them.
private struct LicensesView: View {
    private let text = ["recite-license", "uthmanic-hafs-license"].compactMap { name in
        Bundle.main.url(forResource: name, withExtension: "txt").flatMap { try? String(contentsOf: $0, encoding: .utf8) }
    }.joined(separator: "\n\n————\n\n")

    var body: some View {
        ScrollView {
            Text(text)
                .font(.footnote)
                .textSelection(.enabled)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding()
        }
        .dauraScreen()
        .navigationTitle("Licenses")
        .navigationBarTitleDisplayMode(.inline)
    }
}
