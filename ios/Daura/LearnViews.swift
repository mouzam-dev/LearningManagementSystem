import SwiftUI
import UIKit

struct LearnHubView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        List {
            let places = ChildStore.shared.places
            if places.contains(.qaida) {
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
                                    SupportTitle(section: .qaida, font: .body.weight(.medium))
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
            }

            if places.contains(where: { $0 != .qaida }) {
                Section("Qur'an") {
                    if places.contains(.nazra) {
                        NavigationLink { NazraView() } label: {
                            FeatureRow(title: "Nazra Quran", section: .nazra, subtitle: "Practice Tilawat: listen, repeat and improve", symbol: "mic.fill", tint: .red)
                        }
                    }
                    if places.contains(.hifz) {
                        NavigationLink { HifzView() } label: {
                            FeatureRow(title: "Practice Hifz", section: .hifz, subtitle: "Recite from memory and check each word", symbol: "brain.head.profile.fill", tint: .purple)
                        }
                    }
                }
            }

            if ArabicStore.isShown {
                Section("Arabic language") {
                    NavigationLink { ArabicHomeView() } label: {
                        FeatureRow(title: "Learn Arabic", section: .arabic, subtitle: "Four books of dialogues, words and quizzes", symbol: "character.bubble.fill", tint: .indigo)
                    }
                }
            }

            // A child's Learn is their lessons only.
            if !Family.isChildDevice {
                Section("Prayer and Sunnah") {
                    NavigationLink { LearnDuaView() } label: {
                        FeatureRow(title: "Duas", section: .duas, subtitle: "Daily duas with sound, meaning and source", symbol: "hands.and.sparkles.fill", tint: .teal)
                    }
                    NavigationLink { LearnDuaView(book: .hadith) } label: {
                        FeatureRow(title: "Hadith", section: .hadith, subtitle: "Sahih and hasan, with sound and source", symbol: "quote.bubble.fill", tint: .blue)
                    }
                    NavigationLink { SalahView() } label: {
                        FeatureRow(title: "Learn Salah", section: .salah, subtitle: "The prayer step by step", symbol: "figure.stand", tint: .orange)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Learn")
        .toolbar { if Profiles.shared.isOn { ToolbarItem(placement: .primaryAction) { SwitchProfileButton() } } }
    }
}
