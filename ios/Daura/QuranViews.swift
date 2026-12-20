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
        Group {
            if loading {
                ProgressView("Opening the Qur'an…")
            } else if let error {
                ContentUnavailableView("Qur'an unavailable", systemImage: "wifi.slash", description: Text(error))
            } else {
                List(filtered) { chapter in
                    NavigationLink {
                        QuranReaderView(chapter: chapter)
                    } label: {
                        HStack {
                            Text("\(chapter.id)")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Palette.goldDeep)
                                .frame(width: 32)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(chapter.nameSimple).font(.headline)
                                Text("\(chapter.translatedName) · \(chapter.versesCount) ayat")
                                    .font(.caption)
                                    .foregroundStyle(Palette.muted)
                            }
                            Spacer()
                            Text(chapter.nameArabic)
                                .font(.title3)
                        }
                    }
                }
                .listStyle(.plain)
            }
        }
        .dauraScreen()
        .navigationTitle("Qur'an")
        .searchable(text: $query, prompt: "Surah name or number")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                NavigationLink { LibrarySearchView() } label: { Image(systemName: "magnifyingglass") }
            }
        }
        .task { await load() }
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

struct QuranReaderView: View {
    let chapter: QuranChapterDTO
    @State private var verses: [QuranVerse] = []
    @State private var error: String?
    @State private var translation = 20
    @State private var player: AVPlayer?
    @State private var playing = false

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 18) {
                if chapter.id != 1 && chapter.id != 9 {
                    Text("بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ")
                        .font(.title2)
                        .frame(maxWidth: .infinity)
                        .padding(.top, 8)
                }
                if let error {
                    Text(error).foregroundStyle(.red)
                }
                ForEach(verses) { verse in
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(verse.verseKey)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(Palette.goldDeep)
                            Spacer()
                        }
                        Text(verse.arabic)
                            .font(.system(size: 26))
                            .frame(maxWidth: .infinity, alignment: .trailing)
                            .multilineTextAlignment(.trailing)
                            .environment(\.layoutDirection, .rightToLeft)
                        if translation != 0 {
                            Text(verse.translation)
                                .font(.body)
                                .foregroundStyle(translation == 54 ? Palette.ink : Palette.muted)
                                .environment(\.layoutDirection, translation == 54 ? .rightToLeft : .leftToRight)
                        }
                    }
                    .padding()
                    .background(Palette.card)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                }
            }
            .padding()
        }
        .dauraScreen()
        .navigationTitle(chapter.nameSimple)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button("Saheeh International") { translation = 20 }
                    Button("Al-Hilali & Khan") { translation = 203 }
                    Button("Junagarhi (Urdu)") { translation = 54 }
                } label: {
                    Image(systemName: "textformat")
                }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    Task { await toggleAudio() }
                } label: {
                    Image(systemName: playing ? "pause.fill" : "play.fill")
                }
            }
        }
        .task(id: translation) { await load() }
        .onDisappear { player?.pause() }
    }

    private func load() async {
        do {
            verses = try await QuranAPI.verses(chapter: chapter.id, translation: translation == 0 ? 20 : translation)
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }

    private func toggleAudio() async {
        if playing {
            player?.pause()
            playing = false
            return
        }
        if player == nil, let url = try? await QuranAPI.chapterAudio(chapter: chapter.id) {
            player = AVPlayer(url: url)
        }
        player?.play()
        playing = player != nil
    }
}

struct LibrarySearchView: View {
    @State private var query = ""
    @State private var results: LibraryResults?
    @State private var error: String?
    @State private var searching = false

    var body: some View {
        List {
            if let error { Text(error).foregroundStyle(.red) }
            if let results {
                Section("Qur'an · \(results.quranTotal)") {
                    ForEach(results.quran) { hit in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(hit.surahName) \(hit.surah):\(hit.ayah)").font(.headline)
                            Text(hit.textAr).frame(maxWidth: .infinity, alignment: .trailing)
                            Text(hit.textEn).font(.subheadline).foregroundStyle(Palette.muted)
                        }
                    }
                }
                Section("Hadith · \(results.hadithTotal)") {
                    ForEach(results.hadith) { hit in
                        VStack(alignment: .leading, spacing: 4) {
                            Text("\(hit.collectionTitle) \(hit.hadithNumber)").font(.headline)
                            Text(stripHTML(hit.snippet.isEmpty ? hit.textEn : hit.snippet))
                                .font(.subheadline)
                                .foregroundStyle(Palette.muted)
                        }
                    }
                }
            }
        }
        .navigationTitle("Search")
        .searchable(text: $query, prompt: "Qur'an or hadith")
        .onSubmit(of: .search) { Task { await search() } }
        .overlay { if searching { ProgressView() } }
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
