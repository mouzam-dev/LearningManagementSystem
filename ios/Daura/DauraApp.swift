import SwiftUI

@main
struct DauraApp: App {
    @State private var model = AppModel()
    @AppStorage("appearance") private var appearance = Appearance.system.rawValue

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .tint(Palette.gold)
                .preferredColorScheme(Appearance(rawValue: appearance)?.colorScheme)
        }
    }
}

enum AppTab: Hashable {
    case home, quran, learn, translate, settings
}

struct RootView: View {
    @Environment(AppModel.self) private var model
    @State private var tab: AppTab = .home

    var body: some View {
        TabView(selection: $tab) {
            NavigationStack { HomeView() }
                .tabItem { Label("Home", systemImage: "house") }
                .tag(AppTab.home)
            NavigationStack { QuranListView() }
                .tabItem { Label("Qur'an", systemImage: "book") }
                .tag(AppTab.quran)
            NavigationStack { LearnHubView() }
                .tabItem { Label("Learn", systemImage: "graduationcap") }
                .tag(AppTab.learn)
            NavigationStack { TranslateView() }
                .tabItem { Label("Translate", systemImage: "character.bubble") }
                .tag(AppTab.translate)
            NavigationStack { SettingsView() }
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(AppTab.settings)
        }
        .task {
            if model.location == nil { model.locate() }
            await model.renewAzan()
        }
    }
}
