import SwiftUI

@main
struct DauraApp: App {
    @State private var model = AppModel()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model)
                .tint(Palette.gold)
        }
    }
}

enum AppTab: Hashable {
    case home, quran, learn, prayer, translate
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
            NavigationStack { PrayerHubView() }
                .tabItem { Label("Prayer", systemImage: "moon.stars") }
                .tag(AppTab.prayer)
            NavigationStack { TranslateView() }
                .tabItem { Label("Translate", systemImage: "character.bubble") }
                .tag(AppTab.translate)
        }
        .task {
            if model.location == nil { model.locate() }
            await model.renewAzan()
        }
    }
}
