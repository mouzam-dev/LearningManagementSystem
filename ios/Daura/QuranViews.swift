import AVFoundation
import SwiftUI

struct QuranListView: View {
    @State private var chapters: [QuranChapterDTO] = []
    @State private var query = ""
    @State private var error: String?
    @State private var loading = true

    private var filtered: [QuranChapterDTO] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return chapters }
        return chapters.filter {
            $0.nameSimple.localizedCaseInsensitiveContains(q)
                || $0.nameArabic.contains(q)
                || $0.translatedName.localizedCaseInsensitiveContains(q)
                || String($0.id) == q
        }
    }

    var body: some View {
        List {
            if query.isEmpty {
                Section("Read") {
                    ForEach(MushafKind.allCases) { kind in
                        NavigationLink { MushafReaderView(kind: kind) } label: {
                            let saved = UserDefaults.standard.integer(forKey: kind.pageKey)
                            FeatureRow(title: kind.title,
                                       subtitle: saved > 1 ? "Continue from page \(saved)" : kind.detail,
                                       symbol: kind.symbol, tint: kind.tint)
                        }
                    }
                }
            }
            // Only the list of surahs needs internet; everything above works without it.
            Section(query.isEmpty ? "Surahs" : "Results") {
                if chapters.isEmpty {
                    if let error, !loading {
                        VStack(alignment: .leading, spacing: 10) {
                            Label("The surahs could not be loaded", systemImage: "wifi.slash").font(.headline)
                            Text(error).font(.subheadline).foregroundStyle(Palette.muted)
                            Button("Try Again") { Task { await load() } }.buttonStyle(.bordered)
                        }
                        .padding(.vertical, 4)
                    } else {
                        ProgressView().frame(maxWidth: .infinity).padding(.vertical, 12)
                    }
                }
                ForEach(filtered) { chapter in
                    NavigationLink { FlowingReaderView(startSurah: chapter.id) } label: {
                        SurahRow(chapter: chapter)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .overlay {
            if !query.isEmpty && filtered.isEmpty && !chapters.isEmpty {
                ContentUnavailableView.search(text: query)
            }
        }
        .dauraScreen()
        .navigationTitle("Qur'an")
        .searchable(text: $query, prompt: "Surah name or number")
        .task { if chapters.isEmpty { await load() } }
        .refreshable { await load() }
    }

    private func load() async {
        loading = true
        do {
            chapters = try await QuranAPI.chapters()
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
        loading = false
    }
}

struct SurahRow: View {
    let chapter: QuranChapterDTO

    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                GeometricPattern()
                    .stroke(Palette.gold.opacity(0.55), lineWidth: 1)
                    .frame(width: 38, height: 38)
                Text("\(chapter.id)")
                    .font(.caption.weight(.bold).monospacedDigit())
                    .foregroundStyle(Palette.goldDeep)
            }
            .frame(width: 40, height: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(chapter.nameSimple).font(.body.weight(.semibold))
                Text("\(chapter.revelationPlace.capitalized) · \(chapter.versesCount) ayat")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text(chapter.nameArabic)
                    .arabicFont(size: 21, relativeTo: .title3)
                    .foregroundStyle(Palette.green)
                Text(chapter.translatedName)
                    .font(.caption2)
                    .foregroundStyle(Palette.muted)
                    .lineLimit(1)
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

/// Practice screens that can be opened from a Qur'an reader.
enum QuranPractice: String, Codable, Hashable, Identifiable {
    case nazra, hifz
    var id: Self { self }

    @ViewBuilder var screen: some View {
        switch self {
        case .nazra: NazraView(practising: true)
        case .hifz: HifzView(practising: true)
        }
    }
}

/// The ⋯ menu at the top of a Qur'an reader: one action of its own, and the practice screens.
struct QuranMoreMenu: View {
    let title: String
    let symbol: String
    /// The surah being read, which the practice screen opens at.
    let surah: Int?
    /// The reader can colour the letters by their tajweed.
    var hasTajweed = false
    let action: () -> Void
    let open: (QuranPractice) -> Void
    @AppStorage(TajweedColour.onKey) private var tajweed = false
    @AppStorage(ArabicFont.storageKey) private var arabicFont = ArabicFont.standard.rawValue

    private func practise(_ screen: QuranPractice) {
        // Nazra and Hifz both start from the last surah practised.
        if let surah, (1...114).contains(surah) { UserDefaults.standard.set(surah, forKey: "recite.lastSurah") }
        open(screen)
    }

    var body: some View {
        Menu {
            Button(action: action) { Label(title, systemImage: symbol) }
            if hasTajweed {
                let covered = TajweedLetters.covers(.resolve(arabicFont))
                Toggle(isOn: covered ? $tajweed : .constant(false)) {
                    Label("Tajweed Colours", systemImage: "paintpalette")
                    if !covered { Text("Not in this Arabic font") }
                }
                .disabled(!covered)
            }
            let places = ChildStore.shared.places
            if places.contains(where: { $0 != .qaida }) {
                Section("Practice") {
                    if places.contains(.nazra) {
                        Button { practise(.nazra) } label: { Label("Nazra Quran", systemImage: "mic.fill") }
                    }
                    if places.contains(.hifz) {
                        Button { practise(.hifz) } label: { Label("Practice Hifz", systemImage: "brain.head.profile.fill") }
                    }
                }
            }
        } label: {
            Image(systemName: "ellipsis")
        }
        .accessibilityLabel("More")
    }
}
