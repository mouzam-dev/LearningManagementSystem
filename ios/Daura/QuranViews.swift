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

    /// Where Flowing Text will open, or what it is when it has not been read yet.
    private var flowingSubtitle: String {
        let surah = UserDefaults.standard.integer(forKey: "flowing.surah")
        let ayah = max(1, UserDefaults.standard.integer(forKey: "flowing.ayah"))
        guard surah > 0, let chapter = chapters.first(where: { $0.id == surah }) else {
            return "Ayah by ayah, with translation and your font"
        }
        return "Continue from \(chapter.nameSimple) \(surah):\(ayah)"
    }

    var body: some View {
        List {
            if query.isEmpty {
                Section("Read") {
                    NavigationLink { FlowingReaderView() } label: {
                        FeatureRow(title: "Flowing Text", subtitle: flowingSubtitle,
                                   symbol: "text.alignright", tint: Palette.gold)
                    }
                    ForEach(MushafKind.allCases) { kind in
                        NavigationLink { MushafReaderView(kind: kind) } label: {
                            let saved = UserDefaults.standard.integer(forKey: kind.pageKey)
                            FeatureRow(title: kind.title,
                                       subtitle: saved > 1 ? "Continue from page \(saved)" : kind.detail,
                                       symbol: kind == .fifteen ? "book.closed.fill" : "books.vertical.fill",
                                       tint: kind == .fifteen ? Palette.green : Palette.goldDeep)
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
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink { LibrarySearchView() } label: {
                    Image(systemName: "text.magnifyingglass")
                }
                .accessibilityLabel("Search the Qur'an and hadith")
            }
            ToolbarItem(placement: .topBarTrailing) { ProfileButton() }
        }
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

private struct SurahRow: View {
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

/// A vertical slider on the reader's edge: drag up for larger Arabic, down for smaller, and watch the
/// verses resize as you go.
struct ArabicSizeSlider: View {
    @Binding var value: Double
    let range: ClosedRange<Double>
    var onTouch: () -> Void
    @State private var dragging = false

    private let thumb: CGFloat = 28
    private var fraction: Double { (value - range.lowerBound) / (range.upperBound - range.lowerBound) }

    var body: some View {
        VStack(spacing: 10) {
            Text("ع")
                .arabicFont(size: 26)
                .foregroundStyle(Palette.ink)
            GeometryReader { geo in
                let travel = geo.size.height - thumb
                ZStack(alignment: .bottom) {
                    Capsule()
                        .fill(Color.primary.opacity(0.12))
                        .frame(width: 6)
                    Capsule()
                        .fill(Palette.gold)
                        .frame(width: 6, height: thumb / 2 + travel * fraction)
                    Circle()
                        .fill(.white)
                        .frame(width: thumb, height: thumb)
                        .overlay(Circle().strokeBorder(Palette.gold, lineWidth: 2))
                        .shadow(color: .black.opacity(0.15), radius: 3, y: 1)
                        .scaleEffect(dragging ? 1.15 : 1)
                        .offset(y: -travel * fraction)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                .contentShape(Rectangle())
                .highPriorityGesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { drag in
                            dragging = true
                            let position = 1 - min(max((drag.location.y - thumb / 2) / max(travel, 1), 0), 1)
                            let next = (range.lowerBound + position * (range.upperBound - range.lowerBound)).rounded()
                            if next != value { value = next }
                            onTouch()
                        }
                        .onEnded { _ in
                            dragging = false
                            onTouch()
                        }
                )
            }
            .frame(width: 44, height: 240)
            Text("ع")
                .arabicFont(size: 15)
                .foregroundStyle(Palette.ink)
        }
        .padding(.vertical, 16)
        .frame(width: 58)
        .glassBackground(in: Capsule())
        .overlay(alignment: .leading) {
            if dragging {
                Text("\(Int(value))")
                    .font(.headline.monospacedDigit())
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Palette.goldDeep, in: Capsule())
                    .offset(x: -56)
                    .transition(.opacity)
            }
        }
        .animation(.snappy(duration: 0.2), value: dragging)
        .sensoryFeedback(.selection, trigger: Int(value) / 2)
        .accessibilityElement()
        .accessibilityLabel("Arabic text size")
        .accessibilityValue("\(Int(value)) points")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: value = min(range.upperBound, value + 2)
            case .decrement: value = max(range.lowerBound, value - 2)
            default: break
            }
            onTouch()
        }
    }
}

struct LibrarySearchView: View {
    @State private var query = ""
    @State private var results: LibraryResults?
    @State private var error: String?
    @State private var searching = false
    @State private var scope = Scope.all

    enum Scope: String, CaseIterable { case all = "All", quran = "Qur'an", hadith = "Hadith" }

    var body: some View {
        List {
            if let error {
                Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.red)
            }
            if let results {
                if scope != .hadith && !results.quran.isEmpty {
                    Section("Qur'an · \(results.quranTotal)") {
                        ForEach(results.quran) { hit in
                            VStack(alignment: .leading, spacing: 8) {
                                HStack {
                                    Text(hit.surahName).font(.subheadline.weight(.semibold))
                                    Spacer()
                                    Badge(text: "\(hit.surah):\(hit.ayah)", tint: Palette.goldDeep)
                                }
                                ArabicVerseText(hit.textAr, size: 20, relativeTo: .body)
                                Text(hit.textEn).font(.subheadline).foregroundStyle(Palette.muted)
                            }
                            .padding(.vertical, 4)
                            .textSelection(.enabled)
                        }
                    }
                }
                if scope != .quran && !results.hadith.isEmpty {
                    Section("Hadith · \(results.hadithTotal)") {
                        ForEach(results.hadith) { hit in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(hit.collectionTitle).font(.subheadline.weight(.semibold))
                                    Spacer()
                                    Badge(text: "#\(hit.hadithNumber)", tint: Palette.goldDeep)
                                }
                                Text(stripHTML(hit.snippet.isEmpty ? hit.textEn : hit.snippet))
                                    .font(.subheadline)
                                    .foregroundStyle(Palette.muted)
                            }
                            .padding(.vertical, 4)
                            .textSelection(.enabled)
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Search")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Words from the Qur'an or hadith")
        .searchScopes($scope) {
            ForEach(Scope.allCases, id: \.self) { Text($0.rawValue).tag($0) }
        }
        .onSubmit(of: .search) { Task { await search() } }
        .overlay {
            if searching {
                ProgressView()
            } else if results == nil && error == nil {
                ContentUnavailableView("Search the library", systemImage: "text.magnifyingglass", description: Text("Find an ayah or a hadith by its words, in English or Arabic."))
            } else if let results, results.quran.isEmpty && results.hadith.isEmpty {
                ContentUnavailableView.search(text: query)
            }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard q.count >= 2 else { return }
        searching = true
        defer { searching = false }
        do {
            results = try await APIClient().get(API.url("library/search", query: ["q": q, "scope": "all"]))
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}
