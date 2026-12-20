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
    case today, quran, learn, prayer, translate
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
            Tab("Translate", systemImage: "waveform", value: AppTab.translate) {
                NavigationStack { TranslateView() }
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
        case "translate": self = .translate
        default: return nil
        }
    }

    var rawValue: String {
        switch self {
        case .today: "today"
        case .quran: "quran"
        case .learn: "learn"
        case .prayer: "prayer"
        case .translate: "translate"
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

/// The account button every tab's root screen shows at the top right. It opens Settings, where signing in is optional.
struct ProfileButton: View {
    @Environment(AppModel.self) private var model
    @State private var showSettings = false

    var body: some View {
        Button { showSettings = true } label: {
            if let user = model.user {
                Text(String(user.firstName.prefix(1)) + String(user.lastName.prefix(1)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(.white)
                    .frame(width: 30, height: 30)
                    .background(Palette.green.gradient, in: Circle())
            } else {
                Image(systemName: "person.crop.circle")
            }
        }
        .accessibilityLabel("Settings and account")
        .sheet(isPresented: $showSettings) {
            NavigationStack { SettingsView() }
        }
    }
}
