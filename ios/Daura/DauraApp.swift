import SwiftUI

@main
struct DauraApp: App {
    @State private var model: AppModel
    @UIApplicationDelegateAdaptor(FamilyAppDelegate.self) private var familyDelegate
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue
    @Environment(\.scenePhase) private var scenePhase

    init() {
        News.shared.start(isNewInstall: SharedStore.migrate())
        SupportLanguage.start()
        let model = AppModel()
        _model = State(initialValue: model)
        WidgetSync.start(model)
        FamilyDevice.start()
        Profiles.shared.start(model)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .tint(Palette.green)
                .onChange(of: appearance, initial: true) { _, value in Appearance(rawValue: value)?.apply() }
        }
        .onChange(of: scenePhase) { _, phase in
            // A widget may have ticked a prayer; and the widgets should show where reading and lessons stopped.
            if phase == .background { Profiles.shared.wentToBackground() } else { Profiles.shared.cameBack() }
            if phase == .active {
                PrayerLog.shared.reload()
                FamilyDevice.opened()
            }
            WidgetSync.refresh()
        }
    }
}

enum AppTab: Hashable {
    case today, quran, learn, ask, settings
}

/// How search is named: a child's profile has it without the AI.
@MainActor enum AskTab {
    static var title: String { Family.isChildDevice ? "Search" : "Ask AI" }
    static var symbol: String { Family.isChildDevice ? "magnifyingglass" : "sparkle.magnifyingglass" }
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @SceneStorage("tab") private var tab: AppTab = .today
    /// Prayer times are open on Today.
    @State private var showPrayer = false
    @SceneStorage("pad.section") private var section: PadSection = .today
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var family = FamilySession.shared
    /// The code of a "Connect a device" link that opened the app.
    @State private var pairing: PairingCode?
    @State private var profiles = Profiles.shared
    @State private var alerts = FamilyAlerts.shared
    @State private var offer = SupportOffer.shared
    /// Goes up to show Settings from its start, not the page left open in it.
    @State private var settingsTurn = 0
    /// A finished lesson that was tapped in an alert.
    @State private var result: FamilyAlerts.Result?
    /// Something for the parent, opened while a child's profile or the profile screen shows. It waits for the check.
    @State private var waiting: ForParent?
    @State private var asking = false
    @State private var started = false
    /// A widget's link opened the app before a profile was chosen, and says where to go after.
    @State private var linked = false
    @State private var news = News.shared
    @State private var again = ReadingAgain.shared
    @AppStorage(ReadingAyah.openKey) private var isReading = false

    /// It is for the parent, and waits while the app reopened in Reading Mode.
    private var showsNews: Bool {
        started && news.isDue && !profiles.isChoosing && !Family.isChildDevice && !(again.isShown && isReading)
    }

    private struct PairingCode: Identifiable {
        var code: String
        var id: String { code }
    }

    private enum ForParent {
        case pair(String)
        case result(FamilyAlerts.Result)
    }

    private func open(_ item: ForParent) {
        guard profiles.isMyself else {
            waiting = item
            asking = profiles.childID != nil // on the profile screen the parent chooses Myself there
            return
        }
        waiting = nil
        switch item {
        case .pair(let code): pairing = PairingCode(code: code)
        case .result(let found): result = found
        }
    }

    var body: some View {
        Group {
            // A full iPad window gets the sidebar; the iPhone, and an iPad window too narrow for it, keep the tabs.
            if profiles.isChoosing {
                ProfilesScreen()
            } else if sizeClass == .regular {
                PadRootView(section: $section).id(profiles.turn)
            } else {
                tabs.id(profiles.turn)
            }
        }
        .onAppear {
            // On a shared device the app starts on Today, not where the last person, maybe a child, left it.
            guard !started else { return }
            started = true
            if profiles.isOn { (tab, section) = (.today, .today) }
            guard !profiles.isChoosing, profiles.childID == nil else { return }
            ReadingAgain.shared.start()
            if ReadingAgain.shared.isShown { (tab, section) = (.today, .today) }
        }
        .onChange(of: profiles.current) { _, now in
            guard now != .choosing else { return }
            // A child starts on their lessons, a parent on Today; never in the last person's settings.
            if !linked { (tab, section) = now == .myself ? (.today, .today) : (.learn, PadSection.qaida.allowed) }
            linked = false
        }
        .onChange(of: profiles.current) { _, now in
            guard let item = waiting, !asking else { return }
            if now == .myself { open(item) } else if now != .choosing { waiting = nil }
        }
        .onChange(of: alerts.tapped, initial: true) { _, tapped in
            guard let tapped else { return }
            alerts.tapped = nil
            ReadingAgain.shared.isShown = false
            open(.result(tapped))
        }
        .fullScreenCover(isPresented: $asking, onDismiss: {
            guard let item = waiting else { return }
            profiles.isMyself ? open(item) : (waiting = nil)
        }) {
            ParentGate {
                profiles.openMyself()
                asking = false
            } cancel: { asking = false }
        }
        .sheet(item: $result) { FinishedLessonView(result: $0) }
        .onOpenURL { url in
            // The link says where to go.
            ReadingAgain.shared.isShown = false
            // The Camera app read a parent's "Connect a device" code.
            if let code = FamilyLink.code(from: url) {
                if FamilyAPI.isSetUp, family.role == .none { open(.pair(code)) }
                return
            }
            guard let link = DauraLink(url: url) else { return }
            tab = AppTab(link)
            showPrayer = [.prayer, .tracker, .qibla].contains(link)
            section = PadSection(link)
            linked = profiles.isChoosing
        }
        .task {
            if model.location == nil { model.locate() }
            await model.renewAzan()
        }
        .task(id: family.isPairedDevice) {
            // A child's device left open learns within half a minute that a parent removed it.
            while family.isPairedDevice, !Task.isCancelled {
                try? await Task.sleep(for: .seconds(30))
                if UIApplication.shared.applicationState == .active, family.isPairedDevice { await family.refresh() }
            }
        }
        .sheet(item: $pairing) { pairing in
            NavigationStack { PairDeviceView(code: pairing.code) }
        }
        .alert("Family", isPresented: Binding(get: { family.notice != nil }, set: { if !$0 { family.notice = nil } })) {
            Button("OK") { family.notice = nil }
        } message: {
            Text(family.notice ?? "")
        }
        .alert("Use \(offer.language?.name ?? "") across the app?", isPresented: Binding(get: { offer.language != nil }, set: { if !$0 { offer.language = nil } })) {
            Button("Change in Settings") {
                settingsTurn += 1
                (tab, section) = (.settings, .settings)
            }
            Button("Not Now", role: .cancel) {}
        } message: {
            Text("You changed the translation here only. Supporting Language in Settings also shows the names in Learn in this language.")
        }
        .accessibilityHidden(showsNews)
        .overlay {
            if showsNews {
                NewsSplash { withAnimation(.easeOut(duration: 0.35)) { news.close() } }.transition(.opacity)
            }
        }
        .statusBarHidden(showsNews)
    }

    private var tabs: some View {
        TabView(selection: $tab) {
            Tab("Today", systemImage: "sun.horizon", value: AppTab.today) {
                NavigationStack { HomeView(tab: $tab, showPrayer: $showPrayer) }
            }
            Tab("Qur'an", systemImage: "book", value: AppTab.quran) {
                NavigationStack { QuranListView() }
            }
            Tab("Learn", systemImage: "graduationcap", value: AppTab.learn) {
                NavigationStack { LearnHubView() }
            }
            Tab(AskTab.title, systemImage: AskTab.symbol, value: AppTab.ask) {
                NavigationStack { AskView() }
            }
            Tab("Settings", systemImage: "gearshape", value: AppTab.settings) {
                NavigationStack { SettingsView(showsDone: false) }.id(settingsTurn)
            }
        }
        .modifier(MinimizingTabBar())
    }
}

extension AppTab {
    /// The tab a widget's link opens on iPhone.
    init(_ link: DauraLink) {
        switch link {
        // Prayer times open from Today.
        case .today, .prayer, .tracker, .qibla: self = .today
        case .quran: self = .quran
        case .learn, .qaida, .nazra, .hifz: self = .learn
        }
    }
}

extension PadSection {
    /// The sidebar section a widget's link opens on iPad.
    init(_ link: DauraLink) {
        switch link {
        case .today: self = .today
        case .quran: self = .quran
        case .learn, .qaida: self = .qaida
        case .nazra: self = .nazra
        case .hifz: self = .hifz
        case .prayer: self = .prayer
        case .tracker: self = .tracker
        case .qibla: self = .qibla
        }
    }
}

extension AppTab: RawRepresentable {
    init?(rawValue: String) {
        switch rawValue {
        case "today": self = .today
        case "quran": self = .quran
        case "learn": self = .learn
        case "ask": self = .ask
        case "settings": self = .settings
        default: return nil
        }
    }

    var rawValue: String {
        switch self {
        case .today: "today"
        case .quran: "quran"
        case .learn: "learn"
        case .ask: "ask"
        case .settings: "settings"
        }
    }
}

/// On iOS 26 and later the tab bar shrinks while reading so long pages get the screen.
private struct MinimizingTabBar: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            content
        }
    }
}
