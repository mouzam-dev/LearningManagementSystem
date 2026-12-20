import SwiftUI
import UIKit

struct LearnHubView: View {
    @Environment(AppModel.self) private var model

    var body: some View {
        List {
            Section {
                NavigationLink { QaidaView() } label: {
                    HStack(spacing: 14) {
                        Text("أ ب ت")
                            .arabicFont(size: 23, relativeTo: .title2)
                            .foregroundStyle(Palette.goldDeep)
                            .frame(width: 76, height: 64)
                            .background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 5) {
                            Text("Noorani Qaida").font(.headline)
                            Text(model.qaidaPage > 0 ? "Page \(model.qaidaPage) of 39" : "Tap any letter to hear it")
                                .font(.subheadline)
                                .foregroundStyle(Palette.muted)
                            ProgressView(value: Double(model.qaidaPage), total: 39).tint(Palette.gold)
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
                NavigationLink { ReciteView(memorize: true) } label: {
                    FeatureRow(title: "Practice Hifz", subtitle: "Recite from memory and check each word", symbol: "brain.head.profile.fill", tint: .purple)
                }
            }

            Section("Knowledge") {
                NavigationLink { ArabicBooksView() } label: {
                    FeatureRow(title: "Learn Arabic", subtitle: "Units with dialogues and audio", symbol: "character.book.closed.fill", tint: .blue)
                }
                NavigationLink { HadithCollectionsView() } label: {
                    FeatureRow(title: "Hadith", subtitle: "Bukhari, Muslim and more", symbol: "text.book.closed.fill", tint: .brown)
                }
            }

            Section("Daura-e-Ilmiyah") {
                NavigationLink { CoursesView() } label: {
                    FeatureRow(title: "Courses", subtitle: "Public courses from the school", symbol: "books.vertical.fill", tint: Palette.green)
                }
                if model.user?.role == "Student" {
                    NavigationLink { MyCoursesView() } label: {
                        FeatureRow(title: "My courses", subtitle: "Your lessons and progress", symbol: "graduationcap.fill", tint: .indigo)
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Learn")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) { ProfileButton() }
        }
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
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(item.titleEn).font(.body.weight(.semibold))
                        Text("\(item.totalHadith.formatted()) hadith")
                            .font(.footnote)
                            .foregroundStyle(Palette.muted)
                    }
                    Spacer()
                    Text(item.titleAr).font(.body).foregroundStyle(Palette.green)
                }
                .padding(.vertical, 2)
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Hadith")
        .overlay {
            if let error, collections.isEmpty {
                ContentUnavailableView("Hadith unavailable", systemImage: "wifi.slash", description: Text(error))
            } else if collections.isEmpty {
                ProgressView()
            }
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
                    HStack(alignment: .top, spacing: 12) {
                        Text(book.bookNumber)
                            .font(.footnote.weight(.semibold).monospacedDigit())
                            .foregroundStyle(Palette.goldDeep)
                            .frame(minWidth: 28, alignment: .leading)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(book.nameEn).font(.body.weight(.medium))
                            Text("\(book.numberOfHadith) hadith").font(.footnote).foregroundStyle(Palette.muted)
                        }
                        Spacer()
                        Text(book.nameAr).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.trailing)
                    }
                }
            }
            if next != nil {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .task { await load(reset: false) }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(collection.titleEn)
        .navigationBarTitleDisplayMode(.inline)
        .overlay { if books.isEmpty && next == nil { ProgressView() } }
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
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Badge(text: "Hadith \(hadith.hadithNumber)", tint: Palette.goldDeep)
                        Spacer()
                        if let grade = hadith.grade, !grade.isEmpty { Badge(text: grade, tint: Palette.green) }
                    }
                    if let chapter = hadith.chapterEn, !chapter.isEmpty {
                        Text(chapter).font(.subheadline.weight(.semibold))
                    }
                    ArabicVerseText(stripHTML(hadith.bodyAr), size: 20, relativeTo: .body)
                    Text(stripHTML(hadith.bodyEn))
                        .font(.subheadline)
                        .foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 8)
                .textSelection(.enabled)
                .contextMenu {
                    ShareLink(item: "\(stripHTML(hadith.bodyEn))\n— \(collection.titleEn) \(hadith.hadithNumber)") {
                        Label("Share", systemImage: "square.and.arrow.up")
                    }
                }
            }
            if next != nil {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .task { await load() }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(book.nameEn)
        .navigationBarTitleDisplayMode(.inline)
        .overlay { if hadiths.isEmpty && next == nil { ProgressView() } }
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
