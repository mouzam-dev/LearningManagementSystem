import SwiftUI

@main
struct DauraApp: App {
    @State private var model: AppModel
    @UIApplicationDelegateAdaptor(FamilyAppDelegate.self) private var familyDelegate
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue
    @Environment(\.scenePhase) private var scenePhase

    init() {
        SharedStore.migrate()
        let model = AppModel()
        _model = State(initialValue: model)
        WidgetSync.start(model)
        FamilyDevice.start()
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
            if phase == .active {
                PrayerLog.shared.reload()
                FamilyDevice.opened()
            }
            WidgetSync.refresh()
        }
    }
}

enum AppTab: Hashable {
    case today, quran, learn, prayer, settings
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @SceneStorage("tab") private var tab: AppTab = .today
    @SceneStorage("pad.section") private var section: PadSection = .today
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var family = FamilySession.shared
    /// The code of a "Connect a device" link that opened the app.
    @State private var pairing: PairingCode?

    private struct PairingCode: Identifiable {
        var code: String
        var id: String { code }
    }

    var body: some View {
        Group {
            // A full iPad window gets the sidebar; the iPhone, and an iPad window too narrow for it, keep the tabs.
            if sizeClass == .regular {
                PadRootView(section: $section)
            } else {
                tabs
            }
        }
        .onOpenURL { url in
            // The Camera app read a parent's "Connect a device" code.
            if let code = FamilyLink.code(from: url) {
                if FamilyAPI.isSetUp, family.role == .none { pairing = PairingCode(code: code) }
                return
            }
            guard let link = DauraLink(url: url) else { return }
            tab = AppTab(link)
            section = PadSection(link)
        }
        .task {
            if model.location == nil { model.locate() }
            await model.renewAzan()
        }
        .task(id: family.isChildDevice) {
            // A child's device left open learns within half a minute that a parent removed it.
            while family.isChildDevice, !Task.isCancelled {
                try? await Task.sleep(for: .seconds(30))
                if UIApplication.shared.applicationState == .active, family.isChildDevice { await family.refresh() }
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
    }

    private var tabs: some View {
        TabView(selection: $tab) {
            Tab("Today", systemImage: "sun.horizon", value: AppTab.today) {
                NavigationStack { HomeView(tab: $tab) }
            }
            Tab("Qur'an", systemImage: "book", value: AppTab.quran) {
                NavigationStack { QuranListView() }
            }
            Tab("Learn", systemImage: "graduationcap", value: AppTab.learn) {
                NavigationStack { LearnHubView() }
            }
            Tab("Prayer", systemImage: "moon.stars", value: AppTab.prayer) {
                NavigationStack { PrayerTimesView() }
            }
            Tab("Settings", systemImage: "gearshape", value: AppTab.settings) {
                NavigationStack { SettingsView(showsDone: false) }
            }
        }
        .modifier(MinimizingTabBar())
    }
}

extension AppTab {
    /// The tab a widget's link opens on iPhone.
    init(_ link: DauraLink) {
        switch link {
        case .today: self = .today
        case .quran: self = .quran
        case .learn, .qaida, .nazra, .hifz: self = .learn
        case .prayer, .tracker, .qibla: self = .prayer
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
        case "prayer": self = .prayer
        case "settings": self = .settings
        default: return nil
        }
    }

    var rawValue: String {
        switch self {
        case .today: "today"
        case .quran: "quran"
        case .learn: "learn"
        case .prayer: "prayer"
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
