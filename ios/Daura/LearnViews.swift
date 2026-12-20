import SwiftUI
import UIKit

struct LearnHubView: View {
    var body: some View {
        List {
            NavigationLink { QaidaView() } label: {
                hubRow("Noorani Qaida", "Tap any letter to hear it", "textformat")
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
