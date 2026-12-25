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
    @AppStorage(SupportLanguage.key) private var supportLanguage = SupportLanguage.english
    @AppStorage(TajweedColour.onKey) private var tajweed = false
    @State private var updateMessage: String?
    @State private var checking = false
    @State private var showUpdate = false
    /// A parent's setting opened from a child's profile.
    @State private var locked: LockedSetting?
    /// Off where Settings is a page of its own (the iPad sidebar) rather than a sheet.
    var showsDone = true

    private var versionText: String {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.0"
        let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
        return "\(version) (\(build))"
    }

    /// How the app is set up now, such as "You and 3 children on this iPhone".
    private var accountSubtitle: String {
        if Family.isPairedDevice { return "Connected to a parent" }
        if FamilySession.shared.needsConsent { return "One more step" }
        let all = ChildStore.shared.all.count, away = all - Profiles.shared.children.count
        guard all > 0 else { return "Just me" }
        let people = "You and \(all) \(all == 1 ? "child" : "children")"
        return away == 0 ? "\(people) on this \(Device.name)" : "\(people), \(away) on their own device"
    }

    private var supportLabel: some View {
        Label { Text("Supporting Language").foregroundStyle(Palette.ink) } icon: { Image(systemName: "globe") }
    }
    private var supportValue: some View {
        HStack(spacing: 4) {
            Text(supportLanguage.name).lineLimit(1)
            Image(systemName: "chevron.up.chevron.down").font(.footnote)
        }
    }

    var body: some View {
        Form {
            ProfileSection()
            if Profiles.shared.childID == nil {
                Section {
                    NavigationLink { AccountSetupView() } label: {
                        FeatureRow(title: "Account Setup", subtitle: accountSubtitle, symbol: "person.2.badge.gearshape.fill", tint: Palette.green)
                    }
                }
            } else {
                // In a child's profile these are the parent's, behind the parent's check.
                Section("For Parents") {
                    lockedRow("Account Setup", "person.2.badge.gearshape.fill", Palette.green, .account)
                    lockedRow("Lesson Setup", "slider.horizontal.3", Palette.goldDeep, .lessonSetup)
                    lockedRow("Recitation Checking", "checkmark.bubble.fill", .purple, .checking)
                }
            }
            Section("Appearance") {
                Picker("Theme", selection: $appearance) {
                    ForEach(Appearance.allCases) { option in
                        Text(option.title).tag(option.rawValue)
                    }
                }
                .pickerStyle(.segmented)
                .controlSize(.extraLarge) // a taller strip, easier to tap
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
            }

            Section {
                // Not a Picker: that does nothing when the chosen language is tapped again, which here sets
                // Learn Salah and Duas back to it.
                Menu {
                    ForEach(SupportLanguage.allCases) { language in
                        Toggle(language.name, isOn: Binding(get: { supportLanguage == language }, set: { _ in language.choose() }))
                    }
                } label: {
                    // On one line, unless the text is too large for that.
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 8) { supportLabel; Spacer(minLength: 8); supportValue }
                        VStack(alignment: .leading, spacing: 4) { supportLabel; supportValue }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    // The whole row opens the menu, up to its edges.
                    .padding(.horizontal, 20).padding(.vertical, 12)
                    .contentShape(Rectangle())
                }
                .padding(.horizontal, -20).padding(.vertical, -12)
                .accessibilityLabel("Supporting Language").accessibilityValue(supportLanguage.name)
            } footer: {
                Text("Shown beside the English names in Learn, and used to explain tajweed. It also sets the translations in Learn Salah, Duas and Hadith, which you can change there.")
            }

            Section("Qur'an") {
                if Profiles.shared.childID == nil {
                    NavigationLink { TajweedRulesView() } label: {
                        Label("Recitation Checking", systemImage: "checkmark.bubble")
                    }
                }
                NavigationLink {
                    TajweedColoursView()
                } label: {
                    LabeledContent {
                        Text(tajweed ? "On" : "Off")
                    } label: {
                        Label("Tajweed Colours", systemImage: "paintpalette")
                    }
                }
                NavigationLink {
                    ArabicFontPicker()
                } label: {
                    LabeledContent {
                        Text(ArabicFont.resolve(arabicFont).title)
                    } label: {
                        Label("Arabic Font", systemImage: "textformat")
                    }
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
                Button { model.locate(asked: true) } label: {
                    HStack {
                        FeatureRow(title: "Location", subtitle: nil, symbol: "location.fill", tint: .blue)
                        Spacer()
                        if model.isLocating {
                            ProgressView()
                        } else {
                            Text(model.placeName).foregroundStyle(Palette.muted).lineLimit(1)
                        }
                    }
                }
                .accessibilityHint("Updates your location for prayer times")
            } header: {
                Text("Prayer")
            } footer: {
                if let problem = model.locationError {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(problem).foregroundStyle(.red)
                        if model.locationDenied { OpenSettingsButton().font(.footnote) }
                    }
                } else if let news = model.locationNews {
                    Label(news, systemImage: "checkmark.circle.fill").foregroundStyle(Palette.green)
                } else {
                    Text("Tap Location to update it for prayer times and the Qibla.")
                }
            }

            Section("About") {
                NavigationLink { WhatsNewView() } label: {
                    FeatureRow(title: "What’s New", subtitle: nil, symbol: "sparkles", tint: .orange)
                }
                // Questions, answers and a message form, in the browser.
                Link(destination: WebLink.address("support")) {
                    HStack {
                        FeatureRow(title: "Support", subtitle: nil, symbol: "questionmark.circle.fill", tint: .teal)
                        Spacer()
                        Image(systemName: "arrow.up.right").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted)
                            .accessibilityHidden(true)
                    }
                }
                .accessibilityHint("Opens in the browser")
                NavigationLink { PrivacyView() } label: {
                    FeatureRow(title: "Privacy", subtitle: nil, symbol: "hand.raised.fill", tint: .blue)
                }
                NavigationLink { TermsView() } label: {
                    FeatureRow(title: "Terms of Service", subtitle: nil, symbol: "doc.text.fill", tint: .gray)
                }
                Button {
                    Task { await checkForUpdates() }
                } label: {
                    HStack {
                        FeatureRow(title: "Check for Updates", subtitle: nil, symbol: "arrow.down.circle.fill", tint: Palette.green)
                        Spacer()
                        if checking {
                            ProgressView()
                        } else {
                            Text(versionText).font(.subheadline.monospacedDigit()).foregroundStyle(Palette.muted)
                        }
                    }
                }
                .disabled(checking)
            }

            Section {
                VStack(spacing: 4) {
                    Text("Daura").font(.footnote.weight(.semibold))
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
        .fullScreenCover(item: $locked) { LockedSettingView(setting: $0) }
        .remindersBlockedAlert()
        .locationFailedAlert()
        .alert("Check for Updates", isPresented: $showUpdate) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(updateMessage ?? "")
        }
    }

    private func lockedRow(_ title: String, _ symbol: String, _ tint: Color, _ setting: LockedSetting) -> some View {
        Button { locked = setting } label: {
            HStack {
                FeatureRow(title: title, subtitle: nil, symbol: symbol, tint: tint)
                Spacer()
                Image(systemName: Profiles.shared.isLocked ? "lock.fill" : "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Palette.muted).accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .accessibilityHint(Profiles.shared.isLocked ? "Asks for a parent" : "")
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
                updateMessage = "You are up to date. Daura \(current) is the latest version."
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
            Section("Version 1.1.4") {
                whatsNew("Reading Mode", "The Qur’an over the whole screen, moving up by itself at your speed. Its button is next to the play button.", "arrow.up.and.down.text.horizontal", Palette.gold)
                whatsNew("Highlight with mic", "In Reading Mode, read aloud: the words light up as you say them and the page keeps your pace. Nothing is judged or recorded.", "mic.fill", .red)
                whatsNew("Mark where you stopped", "In Reading Mode, with the mic off, press and hold a word. Its place is kept, and a green tick shows it. Hold it again to take the mark away.", "checkmark.circle.fill", Palette.green)
                whatsNew("Back to your ayah", "Close Daura while in Reading Mode and it opens there again: at your mark, or with the mic on at the ayah you last read. The words blink twice.", "arrow.uturn.backward.circle.fill", .indigo)
                whatsNew("Reading and listening", "Each keeps its own place in the Qur’an, with a card of its own on Today. Continue Reading opens straight in Reading Mode.", "books.vertical.fill", Palette.green)
                whatsNew("View Options", "Ayat running on or each on a new line, the text size, the line height, ayah numbers and translation. In the menu of a surah.", "textformat.size", .teal)
                whatsNew("Hadith", "Short sahih and hasan hadith in Learn, each with its sound, meaning, book and grade.", "quote.bubble.fill", .blue)
                whatsNew("Tajweed colours", "See the rules in colour while you read a surah ayah by ayah. Choose the Tarteel, Mushaf or Qamar colours in Settings, under Tajweed Colours.", "paintpalette.fill", .orange)
                whatsNew("Tajweed in Urdu", "With Urdu as your supporting language, tajweed is explained in Urdu.", "character.bubble.fill", .blue)
                whatsNew("Verse of the day in Urdu", "On Today and in its widget, in your supporting language.", "quote.opening", Palette.green)
                whatsNew("A simpler surah screen", "The surah’s name in your Arabic font, and one menu with View Options and practice.", "book.fill", Palette.gold)
                whatsNew("The next prayer at a glance", "Prayer Times opens with a ring that fills up to the next prayer.", "clock.fill", .indigo)
                whatsNew("Clearer location updates", "Update Location now tells you what it found, or what to turn on.", "location.fill", .teal)
            }
            // Only where Learn Arabic itself is shown.
            if ArabicStore.isShown {
                Section("Version 1.1.3") {
                    whatsNew("Learn Arabic", "Four books of dialogues, words and quizzes, from greetings onwards. Tap a line to hear it, or play the whole dialogue. In Learn.", "character.bubble.fill", .indigo)
                    whatsNew("Lessons without internet", "Download a unit’s audio from its page and learn offline.", "arrow.down.circle.fill", Palette.green)
                }
            }
            Section("Version 1.1.2") {
                whatsNew("Profiles on one device", "Share one \(Device.name) with your children. Each opens their own lessons with a tap; you plan in Myself, which you can lock with Face ID. In Settings, under Account Setup.", "person.crop.circle.badge.checkmark", .blue)
                whatsNew("Just their own lessons", "In a child’s profile, Learn shows only the tracks you chose for them.", "graduationcap.fill", Palette.green)
            }
            Section("Version 1.1.1") {
                if FamilyAPI.isSetUp {
                    whatsNew("Family", "Plan a lesson on your phone and it appears on your child’s iPad. See who practised today, their scores and what they missed. In Settings, under Account Setup.", "person.2.badge.gearshape.fill", Palette.green)
                }
                whatsNew("Quizzes", "Set a quiz in the Noorani Qaida, Nazra Quran or Practice Hifz: what it covers, how much to ask, the passing marks, retries and a due date. The app picks at random, and your child answers without the reciter’s help.", "checklist.checked", .orange)
                whatsNew("Your child on camera", "A quiz can film your child while they answer, and a Qaida lesson can too with Record video. They appear in a corner of the video you share, and when you review the recitation.", "video.badge.plus", .red)
                whatsNew("Simpler sharing", "In Nazra Quran and Practice Hifz, one Share panel holds the PDF, the audio and the video.", "square.and.arrow.up", .purple)
            }
            Section("Version 1.1.0") {
                whatsNew("Lessons in Nazra Quran and Practice Hifz", "Plan lessons day by day for each child, by lines of the mushaf. Hifz starts from An-Nas and adds revision every day.", "calendar.badge.plus", Palette.green)
                whatsNew("Review the recitation", "Play a finished lesson back over the whole screen: your child’s own voice, with every word or letter lighting up in its colour.", "play.rectangle.fill", Palette.green)
                whatsNew("One child, several tracks", "A child can learn in the Noorani Qaida, Nazra Quran and Practice Hifz at once. Choose them in Settings.", "person.2.fill", .blue)
                whatsNew("Better lesson videos", "Ayat add up line by line as they are recited, and Qaida letters collect in a row.", "video.fill", .purple)
                whatsNew("To do, Due and Passed", "Lesson history shows what is for today, what is late and what is done.", "checklist", .orange)
                whatsNew("Tajweed mode", "Nazra Quran and Practice Hifz can also give tips on madd, ghunnah, qalqalah and more. Choose the rules in Settings.", "text.badge.checkmark", Palette.green)
                whatsNew("Qaida lessons for your children", "Add each child, plan their lessons day by day, and follow their scores and progress.", "figure.2.and.child.holdinghands", Palette.gold)
                whatsNew("Continue a lesson later", "Close a Qaida lesson part way and go on from there within 7 days.", "clock.arrow.circlepath", Palette.gold)
                whatsNew("Share a lesson", "As a picture, PDF, recording or video, with the full report.", "square.and.arrow.up", .purple)
                whatsNew("Better reports", "See which words and rules to practise, tap a word to hear it, and share the report.", "doc.text.magnifyingglass", .blue)
                whatsNew("Choose your ayat", "Pick the first and last ayah to practise, handy for long surahs.", "list.number", .red)
                whatsNew("Widgets", "Prayer times, the prayer tracker, the Qur’an and lessons on your Home Screen and Lock Screen.", "square.grid.2x2.fill", .orange)
                whatsNew("Roomier on iPad", "Nazra Quran and Practice Hifz use the whole screen.", "ipad.landscape", .indigo)
                whatsNew("A shorter list of translations", "Two in English and two in Urdu.", "character.bubble.fill", .gray)
            }
            Section("Version 1.0.0") {
                whatsNew("A fresh design", "A Today screen with the next prayer, and a cleaner look on every screen.", "sparkles", .orange)
                whatsNew("Nazra Quran and Practice Hifz", "Recite and have each word checked, right on your \(Device.name).", "mic.fill", .red)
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

/// A page of Daura's website, opened in the browser.
private struct WebLink: View {
    let title: String
    let page: String

    static func address(_ page: String) -> URL { URL(string: "https://mujassir.com/daura-ilmiyah/\(page)/")! }

    var body: some View {
        Link(destination: Self.address(page)) {
            Label(title, systemImage: "arrow.up.right").frame(minHeight: 32)
        }
        .buttonStyle(.bordered)
        .tint(Palette.green)
        .accessibilityHint("Opens in the browser")
    }
}

struct PrivacyView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                WebLink(title: "Read the Full Privacy Policy", page: "privacy")
                Text("Daura has no ads and no analytics, and does not sell your information. It works fully without an account; nothing below about families applies unless a parent signs in.")
                Text("Location is used on this \(Device.name) to work out prayer times and the Qibla. It is not sent to Daura.")
                Text("In the Noorani Qaida, Nazra Quran and Practice Hifz, your recitation is checked on this \(Device.name) and never leaves it. In practice on your own, a recording is held in memory for your report, and saved as a temporary file only when you share it. Recordings of lessons are kept on this \(Device.name) so you can review them, until you delete them, and leave it only when you share.")
                Text("The camera is used only if you turn on Record video for a Noorani Qaida lesson, or Require camera for a quiz, or to scan the code that connects a child’s device. The clips of your child are kept on this \(Device.name) with the lesson’s recordings, are left out of backups, and leave it only inside a lesson video that you choose to share, or if a parent turns on Sync Video Recording under Account Setup. Deleting an attempt or its recordings deletes them.")
                Text("Recite-along on the Qur’an pages uses Apple’s speech recognition. Where Arabic is not available on the device, Apple processes the audio under its own privacy policy.")
                Text("Ask AI works only after you allow it. Your question is then sent through Daura’s service on Cloudflare to Claude, an AI made by Anthropic, which names the matching places in the app. Your last two questions and the places found for them go with it, so you can ask a follow-up, and so do short pieces of the hadith found on this \(Device.name); the app forgets them when you tap Start Over or close it. A random number for this \(Device.name) goes with it to Daura’s service, to limit how much is asked in a day; your name, account, voice and children’s details do not. Daura does not keep the questions. Anthropic normally deletes them within 30 days. A child’s profile never uses the AI. You can turn it off in the menu of Ask AI.")
                Text("When you ask by voice, Apple’s speech recognition turns it into text, on the device where it can and otherwise on Apple’s servers.")
                Text("Without the AI, search looks for your words in the app, and sends them to Daura’s server to find matching ayat. A child’s search stays on the \(Device.name).")
                Text("Qur’an text, translations, recitations and lesson audio are downloaded from Quran.com, MP3Quran.net, QuranEnc.com, EveryAyah.com and Daura’s own audio server. Like any website, those servers see your internet address when you download.")
                Text("Your settings, reading place, prayer log and downloads stay on this \(Device.name). You can turn off location, microphone, camera and speech recognition in the Settings app.")
                Text("If you share this \(Device.name) with your children, you can lock your part with Face ID, Touch ID or the passcode. They are checked by iOS; Daura only learns whether it was you.")
                if FamilyAPI.isSetUp {
                    Text("Family").font(.headline).padding(.top, 6)
                    Text("A parent can sign in, with Apple, Google or an email address, to share lessons with a child’s device. Daura then keeps on its server: the parent’s email address and name; each child’s name and age as the parent entered them; the lessons planned; and each result, which is when the child practised, for how long, the score, and which letters, words or ayat were missed. A parent agrees to this before anything about a child is sent.")
                    Text("A child does not sign in and gives no email address. Their device is connected with a one-time code from the parent’s device, and a parent can disconnect it at any time.")
                    Text("Voice recordings stay on the child’s device unless a parent turns on Sync Voice Recording. They are then kept on Daura’s server so the parent can listen, until the attempt or the family’s data is deleted.")
                    Text("Camera clips stay on the child’s device unless a parent turns on Sync Video Recording. Small copies of the clips of Noorani Qaida lessons and quizzes are then sent over Wi-Fi so the parent can watch, and are deleted from Daura’s server after 30 days, or sooner with the attempt or the family’s data.")
                    Text("Only the parents of a family and each child’s own device can see this. It is not used for advertising or tracking and is not shared with anyone else. To alert a parent when a lesson is finished, the device’s notification address is kept and Apple delivers the alert.")
                    Text("A parent can delete the family’s data, or their account, in Settings under Account Setup, Account and Data. It is removed from the server at once and from backups within 30 days.")
                }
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
                WebLink(title: "Read the Full Terms", page: "terms")
                Text("Daura is for learning to read the Qur’an and for the prayer. Use it for your own study.")
                Text("Recitations, translations and lesson material belong to their owners. Use them for your own study.")
                Text("Prayer times, the Qibla, and translations are aids. Check them against a reliable local source when the result matters.")
                Text("The app is provided as it is. Features can change as Daura is updated.")
                Divider().padding(.vertical, 6)
                Credits()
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

/// Where the app's material comes from, and the licences of the speech model and the Qur'an font, which ask to be
/// shown with them. At the end of the Terms of Service.
private struct Credits: View {
    private let text = ["recite-license", "uthmanic-hafs-license", "islam-basics-license"].compactMap { name in
        Bundle.main.url(forResource: name, withExtension: "txt").flatMap { try? String(contentsOf: $0, encoding: .utf8) }
    }.joined(separator: "\n\n————\n\n")

    /// Where the app's Qur'an text, audio and lesson material come from.
    private static let credits = """
    Qur’an text and the 15-line and 16-line Indo-Pak page layouts: Quranic Universal Library (qul.tarteel.ai).

    Madinah Mushaf: King Fahd Glorious Quran Printing Complex, with its page layout and lettering from Quran.com.

    Recitations, word timings and reciters’ photos: Quran.com. Recitations of Muhammad Ayyub and Ali Al-Hudhaify: MP3Quran.net. Photo of Ali Al-Hudhaify: from a video by the YouTube channel آيات (youtube.com/watch?v=RNuE0D6Bb-M), cropped, licensed under CC BY 3.0 (creativecommons.org/licenses/by/3.0). Ayah recordings: EveryAyah.com.

    Translations: Quran.com and QuranEnc.com. Recorded translations: EveryAyah.com and QuranEnc.com. Tamil translation by Omar Sharif, abridged, and its recording: QuranEnc.com, version 1.0.2.

    The six hadith books: Arabic, English and numbers from Sunnah.com; grades by the scholars named with each hadith. Urdu translations: Maulana Dawud Raz (Bukhari), Sultan Mahmood Jalalpuri (Muslim) and Dr. Abdur Rahman Farywai (Nasa’i, Abu Dawud, Tirmidhi and Ibn Majah), by way of the Hadith API of fawazahmed0 and IslamicUrduBooks.com.

    Noorani Qaida pages: original by Qamar Apps (qamarapps.com), cover redesigned and some pages removed, licensed under CC BY-SA 4.0 (creativecommons.org/licenses/by-sa/4.0).

    Prayer times: Umm al-Qura method, calculated on this device.
    """

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Sources and credits").font(.headline)
            Text(Self.credits)
            Divider()
            Text("Licences").font(.headline)
            Text(text)
        }
        .font(.footnote)
        .textSelection(.enabled)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
