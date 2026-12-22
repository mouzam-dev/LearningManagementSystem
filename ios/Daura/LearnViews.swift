import SwiftUI
import UIKit

struct LearnHubView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        List {
            Section {
                NavigationLink { QaidaHomeView() } label: {
                    HStack(spacing: 14) {
                        Text("أ ب ت")
                            .arabicFont(size: 23, relativeTo: .title2)
                            .foregroundStyle(Palette.goldDeep)
                            .frame(width: 76, height: 64)
                            .background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text("Noorani Qaida").font(.headline)
                                Text(QaidaHomeView.urdu).font(.body.weight(.medium)).urdu().foregroundStyle(Palette.green)
                                    .lineLimit(1).fixedSize()
                            }
                        }
                    }
                    .padding(.vertical, 6)
                }
            } header: {
                Text("Start here")
            } footer: {
                Text("Learn to read Arabic letter by letter, with a recitation for every line.")
            }

            Section("Qur'an") {
                NavigationLink { NazraView() } label: {
                    FeatureRow(title: "Nazra Quran", urdu: NazraView.urdu, subtitle: "Practice Tilawat: listen, repeat and improve", symbol: "mic.fill", tint: .red)
                }
                NavigationLink { HifzView() } label: {
                    FeatureRow(title: "Practice Hifz", urdu: HifzView.urdu, subtitle: "Recite from memory and check each word", symbol: "brain.head.profile.fill", tint: .purple)
                }
            }

            Section("Prayer") {
                NavigationLink { DuasView() } label: {
                    FeatureRow(title: "Duas", subtitle: "Daily supplications with meaning", symbol: "hands.and.sparkles.fill", tint: .teal)
                }
                NavigationLink { SalahView() } label: {
                    FeatureRow(title: "Learn Salah", subtitle: "The prayer step by step", symbol: "figure.stand", tint: .orange)
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Learn")
        .toolbar { if Profiles.shared.isOn { ToolbarItem(placement: .primaryAction) { SwitchProfileButton() } } }
    }
}
