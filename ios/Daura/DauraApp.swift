import SwiftUI

@main
struct DauraApp: App {
    @State private var model = AppModel()
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .tint(Palette.green)
                .onChange(of: appearance, initial: true) { _, value in Appearance(rawValue: value)?.apply() }
        }
    }
}

enum AppTab: Hashable {
    case today, quran, learn, prayer, settings
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @SceneStorage("tab") private var tab: AppTab = .today
    @Environment(\.horizontalSizeClass) private var sizeClass

    var body: some View {
        Group {
            // A full iPad window gets the sidebar; the iPhone, and an iPad window too narrow for it, keep the tabs.
            if sizeClass == .regular {
                PadRootView()
            } else {
                tabs
            }
        }
        .task {
            if model.location == nil { model.locate() }
            await model.renewAzan()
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
