import SwiftUI
import UIKit

// The six hadith books in Learn: the second tab of Hadith (LearnDua.swift), a book's chapters, and a chapter to read.

/// The tabs of Hadith.
enum HadithTab: String, CaseIterable {
    case day = "Day to Day", sitta = "Sihah Sitta"
}

struct HadithTabs: View {
    @Binding var tab: HadithTab

    var body: some View {
        HStack(spacing: 4) {
            ForEach(HadithTab.allCases, id: \.self) { one in
                Button { withAnimation(.snappy) { tab = one } } label: {
                    Text(one.rawValue).font(.subheadline.weight(.semibold))
                        .foregroundStyle(tab == one ? .white : Palette.ink)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(tab == one ? AnyShapeStyle(Palette.greenDeep) : AnyShapeStyle(.clear), in: Capsule())
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(tab == one ? .isSelected : [])
            }
        }
        .padding(4)
        .background(Palette.muted.opacity(0.14), in: Capsule())
        .frame(maxWidth: 520)
        .frame(maxWidth: .infinity)
    }
}

/// The search of Hadith and Duas. It opens with the keyboard; the cross clears it and closes it.
struct LearnSearchField: View {
    @Binding var query: String
    var prompt: String
    var close: () -> Void
    @FocusState private var isTyping: Bool

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass").foregroundStyle(Palette.muted).accessibilityHidden(true)
            TextField(prompt, text: $query)
                .focused($isTyping)
                .submitLabel(.search)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .foregroundStyle(Palette.ink)
                .frame(minHeight: 52)
            Button(action: close) {
                Image(systemName: "xmark").font(.footnote.weight(.bold)).foregroundStyle(Palette.ink)
                    .frame(width: 30, height: 30).background(Palette.muted.opacity(0.18), in: Circle())
                    .frame(width: 44, height: 52).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close search")
        }
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .background(Palette.muted.opacity(0.14), in: Capsule())
        .contentShape(Capsule())
        .onTapGesture { isTyping = true }
        .onAppear { isTyping = true }
    }
}

/// Where someone is in the books: a chapter, and the hadith to begin at.
struct HadithSpot: Hashable {
    var chapter: HadithChapter
    var hadith: Int?
}

/// The hadith last read in the books. 0: none.
private let lastKey = "hadith.books.last"

// MARK: - The six books

/// What is under the tab "Sihah Sitta": a loader until the books are here, then the books, or what the search found.
struct SihahSittaView: View {
    var query: String
    @State private var library = HadithLibrary.shared
    @State private var found: [HadithEntry]?
    @AppStorage(LearnBook.hadith.meaning) private var meaning: DuaMeaning = .standard
    private let columns = [GridItem(.adaptive(minimum: 300), spacing: 12)]

    private var wanted: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let text = library.text {
                if wanted.isEmpty { books(text) } else { results(text) }
            } else {
                loader
            }
        }
        // Whoever comes to the tab wants the books: try again what did not work in the background.
        .onAppear { library.prepare() }
        .task(id: "\(wanted) \(library.canSearch) \(library.text != nil)") {
            guard !wanted.isEmpty else { found = nil; return }
            try? await Task.sleep(for: .milliseconds(250))
            guard !Task.isCancelled else { return }
            let result = await library.find(wanted)
            if !Task.isCancelled { found = result }
        }
    }

    private var loader: some View {
        VStack(spacing: 14) {
            if let error = library.error {
                Image(systemName: "wifi.exclamationmark").font(.largeTitle).foregroundStyle(Palette.goldDeep).accessibilityHidden(true)
                Text(error).font(.subheadline).foregroundStyle(Palette.ink).multilineTextAlignment(.center)
                Button("Try Again") { library.prepare() }.primaryActionStyle()
            } else {
                let share = library.progress ?? 0
                Image(systemName: "books.vertical.fill").font(.largeTitle).foregroundStyle(Palette.goldDeep)
                    .symbolEffect(.pulse).accessibilityHidden(true)
                Text(share < 1 ? "Downloading the six books" : "Opening the books").font(.headline).foregroundStyle(Palette.ink)
                Group { if share > 0, share < 1 { ProgressView(value: share) } else { ProgressView().controlSize(.large) } }
                    .tint(Palette.gold)
                Text(share > 0 && share < 1 ? "\(Int(share * 100))% of \(HadithLibrary.megabytes) MB" : "\(HadithLibrary.megabytes) MB, only once")
                    .font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
                Text("After this they open without internet. You can go on reading Day to Day meanwhile.")
                    .font(.footnote).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .card(padding: 20)
        .accessibilityElement(children: library.error == nil ? .combine : .contain)
    }

    @ViewBuilder private func books(_ text: HadithText) -> some View {
        LazyVGrid(columns: columns, spacing: 12) {
            ForEach(text.books) { book in
                NavigationLink { HadithBookView(book: book) } label: {
                    HStack(spacing: 14) {
                        Text("\(book.id)").font(.headline.monospacedDigit()).foregroundStyle(Palette.goldDeep)
                            .frame(minWidth: 40, minHeight: 40).background(Palette.gold.opacity(0.14), in: RoundedRectangle(cornerRadius: 12))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 4) {
                            HStack {
                                Text(book.en).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                                Spacer(minLength: 8)
                                HadithName(book.ur)
                            }
                            Text("\(text.chapters(of: book).count) chapters · \(book.count.formatted()) hadith").font(.footnote).foregroundStyle(Palette.muted)
                        }
                        Chevron()
                    }
                    .card(padding: 14, radius: 18)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityElement(children: .combine)
            }
        }
        if let share = library.indexing {
            HStack(spacing: 10) {
                ProgressView()
                Text("Getting the search ready, \(Int(share * 100))%. You can read already.").font(.footnote.monospacedDigit()).foregroundStyle(Palette.muted)
            }
            .padding(.top, 4)
        }
        Text("Each hadith shows its number and its grade. The books of Nasa’i, Abu Dawud, Tirmidhi and Ibn Majah also have weak hadith, which are marked.")
            .font(.footnote).foregroundStyle(Palette.muted).padding(.top, 4)
    }

    @ViewBuilder private func results(_ text: HadithText) -> some View {
        if !library.canSearch, found?.isEmpty != false {
            VStack(spacing: 12) {
                ProgressView(value: library.indexing ?? 0).tint(Palette.gold)
                Text("Getting the search ready, \(Int((library.indexing ?? 0) * 100))%").font(.subheadline.monospacedDigit()).foregroundStyle(Palette.ink)
                Text("This is done once. Until then, find a hadith by its number, such as “Bukhari 52”.").font(.footnote).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
            }
            .card(padding: 20)
        } else if let found {
            if found.isEmpty {
                ContentUnavailableView.search(text: wanted)
            } else {
                Text(found.count == 100 ? "The best 100 hadith" : "\(found.count) hadith").font(.footnote).foregroundStyle(Palette.muted)
                LazyVStack(spacing: 12) {
                    ForEach(found) { entry in
                        if let chapter = text.chapter(of: entry.id) {
                            NavigationLink { HadithChapterView(spot: HadithSpot(chapter: chapter, hadith: entry.id)) } label: { HadithResult(entry: entry, meaning: meaning) }.buttonStyle(.plain)
                        }
                    }
                }
            }
        } else {
            ProgressView().frame(maxWidth: .infinity).padding(40)
        }
    }
}

/// A hadith in a list: where it is, its grade and its first lines.
struct HadithResult: View {
    var entry: HadithEntry
    var meaning: DuaMeaning

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                Spacer()
                if let strength = entry.hadith.k { HadithGrade(strength: strength) }
            }
            if meaning == .urdu, let urdu = entry.hadith.ur {
                UrduText(urdu, size: .small).lineLimit(3).multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading).environment(\.layoutDirection, .rightToLeft)
            } else {
                Text(entry.hadith.en.isEmpty ? entry.hadith.ar : entry.hadith.en).font(.subheadline).lineLimit(3)
            }
        }
        .foregroundStyle(Palette.ink)
        .card(padding: 14, radius: 18)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

/// An Arabic or Urdu name beside an English one.
private struct HadithName: View {
    var name: String
    init(_ name: String) { self.name = name }
    var body: some View { UrduText(name, size: .small).foregroundStyle(Palette.green).lineLimit(1).environment(\.layoutDirection, .rightToLeft) }
}

struct HadithGrade: View {
    var strength: FullHadith.Strength
    var body: some View { Badge(text: strength.name, tint: tint) }

    private var tint: Color {
        switch strength {
        case .sahih: Palette.green
        case .hasan: Palette.goldDeep
        case .weak: .orange
        case .fabricated: .red
        }
    }
}

// MARK: - A book

struct HadithBookView: View {
    let book: HadithBook
    @State private var library = HadithLibrary.shared
    @AppStorage(lastKey) private var last = 0

    var body: some View {
        let chapters = library.text?.chapters(of: book) ?? [], current = library.text?.chapter(of: last)?.id
        ScrollView {
            LazyVStack(spacing: 10) {
                HeroCard {
                    HStack {
                        Text(book.en).font(.title3.weight(.semibold))
                        Spacer(minLength: 8)
                        UrduText(book.ur, size: .title).lineLimit(1)
                    }
                    Text("\(chapters.count) chapters · \(book.count.formatted()) hadith").font(.footnote).opacity(0.8)
                }
                .accessibilityElement(children: .combine)
                ForEach(chapters) { chapter in
                    NavigationLink { HadithChapterView(spot: HadithSpot(chapter: chapter)) } label: { row(chapter, isCurrent: last > 0 && chapter.id == current) }.buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .readableWidth()
        }
        .dauraScreen(readable: false)
        .navigationTitle(book.short)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func row(_ chapter: HadithChapter, isCurrent: Bool) -> some View {
        HStack(spacing: 14) {
            Group { if Int(chapter.number) == nil { Image(systemName: "text.book.closed") } else { Text(chapter.number).monospacedDigit() } }
                .font(.subheadline.weight(.semibold)).foregroundStyle(isCurrent ? .white : Palette.goldDeep)
                .frame(minWidth: 40, minHeight: 40)
                .background(isCurrent ? AnyShapeStyle(Palette.gold.gradient) : AnyShapeStyle(Palette.gold.opacity(0.14)), in: RoundedRectangle(cornerRadius: 12))
            VStack(alignment: .leading, spacing: 4) {
                Text(chapter.en).font(.body.weight(.medium)).foregroundStyle(Palette.ink).multilineTextAlignment(.leading)
                HStack {
                    Text("\(chapter.count) hadith · \(chapter.span)").font(.footnote).foregroundStyle(Palette.muted)
                    Spacer(minLength: 8)
                    Text(chapter.ar).arabicFont(size: 17).foregroundStyle(Palette.green).lineLimit(1).minimumScaleFactor(0.7)
                }
            }
            Chevron()
        }
        .card(padding: 14, radius: 18)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}

// MARK: - A chapter

struct HadithChapterView: View {
    let spot: HadithSpot
    @State private var entries: [HadithEntry]?
    @State private var top: Int?
    @State private var library = HadithLibrary.shared
    @AppStorage(lastKey) private var last = 0
    @AppStorage(LearnBook.hadith.meaning) private var meaning: DuaMeaning = .standard

    var body: some View {
        ScrollView {
            if let entries {
                LazyVStack(alignment: .leading, spacing: 14) {
                    ForEach(entries) { entry in
                        // The heading once, over the first hadith under it.
                        HadithCard(entry: entry, meaning: meaning, showsHeading: entry.id == entries.first?.id || entries[entry.id - entries[0].id - 1].hadith.ce != entry.hadith.ce)
                    }
                }
                .scrollTargetLayout()
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .readableWidth()
            } else {
                ProgressView().controlSize(.large).padding(.top, 120)
            }
        }
        .scrollPosition(id: $top, anchor: .top)
        .overlay { if entries?.isEmpty == true { ContentUnavailableView("This chapter could not be opened", systemImage: "book.closed") } }
        .dauraScreen(readable: false)
        .navigationTitle(spot.chapter.en)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Section("Meanings") {
                        Toggle("English", isOn: Binding(get: { meaning != .urdu }, set: { _ in meaning = .english }))
                        Toggle("Urdu (اردو)", isOn: Binding(get: { meaning == .urdu }, set: { _ in meaning = .urdu }))
                    }
                } label: { Label("More", systemImage: "ellipsis") }
            }
        }
        .task {
            guard entries == nil, let text = library.text else { return }
            let chapter = spot.chapter
            entries = await Task.detached(priority: .userInitiated) { text.entries(in: chapter) }.value
            guard let start = spot.hadith ?? entries?.first?.id else { return }
            last = start
            // Once the list is laid out.
            try? await Task.sleep(for: .milliseconds(50))
            top = start
        }
        .onChange(of: top) { if let top { last = top } }
    }
}

private struct HadithCard: View {
    var entry: HadithEntry
    var meaning: DuaMeaning
    var showsHeading: Bool
    @State private var showsGrades = false

    private var hadith: FullHadith { entry.hadith }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if showsHeading, let heading = hadith.ce ?? hadith.ca {
                Text(heading).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    .fixedSize(horizontal: false, vertical: true).padding(.horizontal, 4).padding(.top, 6)
                    .accessibilityAddTraits(.isHeader)
            }
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    Text(entry.name).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    Spacer()
                    if let strength = hadith.k { HadithGrade(strength: strength) }
                    Menu {
                        Button { UIPasteboard.general.string = shared } label: { Label("Copy", systemImage: "doc.on.doc") }
                        ShareLink(item: shared) { Label("Share", systemImage: "square.and.arrow.up") }
                    } label: {
                        Image(systemName: "ellipsis").foregroundStyle(Palette.muted).frame(width: 44, height: 32).contentShape(Rectangle())
                    }
                    .accessibilityLabel("Copy or share \(entry.name)")
                }
                if !hadith.ar.isEmpty { ArabicVerseText(hadith.ar, size: 23, relativeTo: .title3).foregroundStyle(Palette.ink) }
                Divider()
                if meaning == .urdu, let urdu = hadith.ur {
                    UrduText(urdu, size: .text).multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading).environment(\.layoutDirection, .rightToLeft)
                        .foregroundStyle(Palette.ink)
                } else {
                    if meaning == .urdu { Text("No Urdu for this hadith yet.").font(.footnote).foregroundStyle(Palette.muted) }
                    Text(hadith.en.isEmpty ? "No English for this hadith." : hadith.en).foregroundStyle(hadith.en.isEmpty ? Palette.muted : Palette.ink)
                        .fixedSize(horizontal: false, vertical: true)
                }
                if let grades = hadith.g, !grades.isEmpty {
                    DisclosureGroup(isExpanded: $showsGrades) {
                        VStack(alignment: .leading, spacing: 4) {
                            ForEach(grades, id: \.self) { grade in Text("\(grade[1]): \(grade[0])").frame(maxWidth: .infinity, alignment: .leading) }
                        }
                        .padding(.top, 6)
                    } label: { Text("\(grades[0][1]), by \(grades[0][0])") }
                        .font(.footnote).foregroundStyle(Palette.muted).tint(Palette.muted)
                }
            }
            .card(padding: 16, radius: 18)
        }
    }

    private var shared: String {
        let text = meaning == .urdu ? hadith.ur ?? hadith.en : hadith.en
        let grade = hadith.g?.first.map { " (\($0[1]), \($0[0]))" } ?? ""
        return [hadith.ar, text, "— \(entry.name)\(grade)"].filter { !$0.isEmpty }.joined(separator: "\n\n")
    }
}
