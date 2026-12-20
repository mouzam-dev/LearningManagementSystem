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

    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

struct SettingsView: View {
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue
    @State private var updateMessage: String?
    @State private var checking = false
    @State private var showUpdate = false

    private var versionText: String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.0"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
        return "\(version) (\(build))"
    }

    var body: some View {
        Form {
            Section("Appearance") {
                HStack(spacing: 4) {
                    ForEach(Appearance.allCases) { option in
                        let selected = appearance == option.rawValue
                        Button {
                            appearance = option.rawValue
                        } label: {
                            Text(option.title)
                                .font(.body.weight(.semibold))
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .foregroundStyle(selected ? Palette.ink : Palette.muted)
                                .background(selected ? Palette.card : Color.clear)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .contentShape(Capsule())
                        .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
                .padding(4)
                .background(Palette.line)
                .clipShape(Capsule())
                .frame(maxWidth: .infinity)
                .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                .listRowBackground(Color.clear)
            }

            Section {
                LabeledContent("Version", value: versionText)
                NavigationLink("What’s New") { WhatsNewView() }
                NavigationLink("Privacy") { PrivacyView() }
                NavigationLink("Terms of Service") { TermsView() }
                Button {
                    Task { await checkForUpdates() }
                } label: {
                    HStack {
                        Text("Check for Updates")
                        Spacer()
                        if checking { ProgressView() }
                    }
                }
                .disabled(checking)
            }

        }
        .navigationTitle("Settings")
        .scrollContentBackground(.hidden)
        .background(Palette.canvas)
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
                Text("Noorani Qaida plays the recitation when you tap a letter, and keeps going until you press Stop.")
                Text("The letter you are hearing is highlighted, and the black letters stay solid black.")
                Text("Settings lets you choose System, Light, or Dark appearance.")
            }
        }
        .navigationTitle("What’s New")
        .navigationBarTitleDisplayMode(.inline)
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
