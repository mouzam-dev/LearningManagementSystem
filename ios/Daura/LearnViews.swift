import SwiftUI
import UIKit

struct LearnHubView: View {
    var body: some View {
        List {
            NavigationLink { QaidaView() } label: {
                hubRow("Noorani Qaida", "27 lessons, page by page", "textformat")
            }
            NavigationLink { ReciteView(memorize: true) } label: {
                hubRow("Memorize the Qur'an", "Recite from memory. Sign in to check.", "eye")
            }
            NavigationLink { ArabicBooksView() } label: {
                hubRow("Learn Arabic", "Units with dialogues and audio", "character.book.closed")
            }
            NavigationLink { HadithCollectionsView() } label: {
                hubRow("Hadith", "Bukhari, Muslim and more", "text.book.closed")
            }
            NavigationLink { CoursesView() } label: {
                hubRow("Courses", "Public courses at Daura-e-Ilmiyah", "books.vertical")
            }
        }
        .navigationTitle("Learn")
    }

    private func hubRow(_ title: String, _ text: String, _ symbol: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: symbol)
                .foregroundStyle(Palette.goldDeep)
                .frame(width: 36, height: 36)
                .background(Palette.gold.opacity(0.12))
                .clipShape(RoundedRectangle(cornerRadius: 10))
            VStack(alignment: .leading) {
                Text(title).font(.headline)
                Text(text).font(.caption).foregroundStyle(Palette.muted)
            }
        }
        .padding(.vertical, 4)
    }
}

struct QaidaView: View {
    @Environment(AppModel.self) private var model
    @State private var page = 0

    private let lessons: [(Int, String, Int)] = [
        (1, "Single letters", 1), (2, "Joined letters", 3), (3, "Harakat", 7), (4, "Letters of madd", 10),
        (5, "Letters of leen", 16), (6, "Practice", 18), (7, "Tanween", 19), (8, "Tanween and noon sakin", 20),
        (9, "Izhar", 21), (10, "Ikhfa", 22), (11, "Jazm", 23), (12, "Practice: sukoon", 24), (13, "Tashdeed", 25),
        (14, "Rules of raa", 26), (15, "Qamari and shamsi", 27), (16, "Name of Allah", 27), (17, "Rules of waqf", 28),
        (18, "Tashdeed after tashdeed", 29), (19, "Madd", 29), (20, "Tashdeed after madd", 30), (21, "Huroof muqattaat", 30),
        (22, "Meem sakin", 31), (23, "Iqlab", 32), (24, "Idgham", 33), (25, "Rasm ul khatt", 35),
        (26, "Signs of waqf", 37), (27, "Applying all the rules", 38),
    ]

    var body: some View {
        VStack(spacing: 0) {
            if let image = pageImage(page) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(Color.white)
            } else {
                ContentUnavailableView("Page missing", systemImage: "photo")
            }
            HStack {
                Button("Previous") { setPage(page - 1) }.disabled(page == 0)
                Spacer()
                VStack {
                    Text(page == 0 ? "Cover" : (lessons.last { $0.2 <= page }?.1 ?? "Qaida"))
                        .font(.caption.weight(.semibold))
                    Text("Page \(page) of 39").font(.caption2).foregroundStyle(Palette.muted)
                }
                Spacer()
                Button("Next") { setPage(page + 1) }.disabled(page == 39)
            }
            .padding()
            .background(Palette.card)
        }
        .navigationTitle("Noorani Qaida")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu("Lessons") {
                    Button("Cover") { setPage(0) }
                    ForEach(lessons, id: \.0) { lesson in
                        Button("\(lesson.0). \(lesson.1)") { setPage(lesson.2) }
                    }
                }
            }
        }
        .onAppear { page = min(39, max(0, model.qaidaPage)) }
    }

    private func setPage(_ value: Int) {
        page = min(39, max(0, value))
        model.rememberQaida(page)
    }

    private func pageImage(_ page: Int) -> UIImage? {
        let name = String(format: "%02d", page)
        let url = Bundle.main.url(forResource: name, withExtension: "webp", subdirectory: "qaida")
            ?? Bundle.main.url(forResource: name, withExtension: "webp")
        guard let url, let data = try? Data(contentsOf: url) else { return nil }
        return UIImage(data: data)
    }
}

struct HadithCollectionsView: View {
    @State private var collections: [SunnahCollection] = []
    @State private var error: String?

    var body: some View {
        List(collections) { item in
            NavigationLink {
                HadithBooksView(collection: item)
            } label: {
                VStack(alignment: .leading, spacing: 2) {
                    Text(item.titleEn).font(.headline)
                    Text("\(item.titleAr) · \(item.totalHadith) hadith")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                }
            }
        }
        .navigationTitle("Hadith")
        .overlay { if collections.isEmpty && error == nil { ProgressView() } }
        .safeAreaInset(edge: .bottom) {
            if let error { Text(error).font(.footnote).foregroundStyle(.red).padding() }
        }
        .task {
            do {
                collections = try await APIClient().get(API.url("sunnah/collections"))
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct HadithBooksView: View {
    let collection: SunnahCollection
    @State private var books: [SunnahBook] = []
    @State private var page = 1
    @State private var next: Int?

    var body: some View {
        List {
            ForEach(books) { book in
                NavigationLink {
                    HadithListView(collection: collection, book: book)
                } label: {
                    VStack(alignment: .leading) {
                        Text(book.nameEn).font(.headline)
                        Text("\(book.nameAr) · \(book.numberOfHadith)")
                            .font(.caption)
                            .foregroundStyle(Palette.muted)
                    }
                }
            }
            if next != nil {
                Button("More books") { Task { await load(reset: false) } }
            }
        }
        .navigationTitle(collection.titleEn)
        .task { await load(reset: true) }
    }

    private func load(reset: Bool) async {
        if reset { page = 1; books = [] }
        let url = API.url("sunnah/collections/\(collection.name)/books", query: ["page": "\(page)", "limit": "50"])
        guard let wrap: SunnahPage<SunnahBook> = try? await APIClient().get(url) else { return }
        books.append(contentsOf: wrap.data)
        next = wrap.next
        if wrap.next != nil { page += 1 }
    }
}

struct HadithListView: View {
    let collection: SunnahCollection
    let book: SunnahBook
    @State private var hadiths: [SunnahHadith] = []
    @State private var page = 1
    @State private var next: Int?

    var body: some View {
        List {
            ForEach(hadiths) { hadith in
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        Text("Hadith \(hadith.hadithNumber)").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                        Spacer()
                        if let grade = hadith.grade { Text(grade).font(.caption).foregroundStyle(Palette.green) }
                    }
                    if let chapter = hadith.chapterEn, !chapter.isEmpty {
                        Text(chapter).font(.subheadline.weight(.semibold))
                    }
                    Text(stripHTML(hadith.bodyAr))
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .multilineTextAlignment(.trailing)
                    Text(stripHTML(hadith.bodyEn))
                        .font(.subheadline)
                        .foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 6)
            }
            if next != nil {
                Button("More hadith") { Task { await load() } }
            }
        }
        .navigationTitle(book.nameEn)
        .task { await load() }
    }

    private func load() async {
        let path = "sunnah/collections/\(collection.name)/books/\(book.bookNumber)/hadiths"
        let url = API.url(path, query: ["page": "\(page)", "limit": "20"])
        guard let wrap: SunnahPage<SunnahHadith> = try? await APIClient().get(url) else { return }
        hadiths.append(contentsOf: wrap.data)
        next = wrap.next
        if wrap.next != nil { page += 1 }
    }
}
