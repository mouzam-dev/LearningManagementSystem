import SwiftUI

/// A child learning with the app. Practice areas keep their own results, under the child's id.
struct Child: Codable, Hashable, Identifiable {
    var id = UUID()
    var name: String
    var age: Int?
    var relation: Relation?
    /// The first place the child learns in. nil is the Noorani Qaida, where every child was before there was a choice.
    var stage: Stage?
    /// Every place the child learns in, when more than the one above was ever chosen.
    var stages: [Stage]?

    /// A child can learn in several places at once: the Qaida, reading the Qur'an, and memorising it.
    enum Stage: String, Codable, CaseIterable, Identifiable {
        case qaida, nazra, hifz

        var id: String { rawValue }
        var title: String { self == .qaida ? "Noorani Qaida" : self == .nazra ? "Nazra Quran" : "Practice Hifz" }
        /// Shorter, where three have to fit beside each other.
        var short: String { self == .qaida ? "Qaida" : self == .nazra ? "Nazra" : "Hifz" }
        /// The lessons of this place, for the two in the Qur'an.
        var practice: QuranPractice? { self == .nazra ? .nazra : self == .hifz ? .hifz : nil }
    }

    /// In the order of learning. Never empty.
    var places: [Stage] {
        let chosen = Stage.allCases.filter { (stages ?? [stage ?? .qaida]).contains($0) }
        return chosen.isEmpty ? [.qaida] : chosen
    }

    mutating func setPlaces(_ chosen: Set<Stage>) {
        stages = Stage.allCases.filter(chosen.contains)
        stage = places[0]
    }

    enum Relation: String, Codable, CaseIterable, Identifiable {
        case son, daughter

        var id: String { rawValue }
        var title: String { self == .son ? "Son" : "Daughter" }
        var symbol: String { self == .son ? "figure.stand" : "figure.stand.dress" }
        var tint: Color { self == .son ? .blue : .pink }
    }
}

/// The children added on this device, and the one practising now. Shared by every practice area.
@MainActor @Observable
final class ChildStore {
    static let shared = ChildStore()

    /// Every child kept on this device, by name.
    private var kept: [Child] = []
    /// On a child's own device (issue #15): the one child it shows. nil everywhere else. Set as the app starts.
    private(set) var only: UUID?
    /// The children shown: all of them, or on a child's own device only that child.
    var children: [Child] { only.map { id in kept.filter { $0.id == id } } ?? kept }
    /// The app always opens on "Myself".
    private var selected: UUID?
    /// Whether a list was ever saved on this device.
    private(set) var isKept = false

    /// The child practising; nil for practice without one. A child's own device is always theirs.
    var child: Child? { children.first { $0.id == (only ?? selected) } }

    private static let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    private static let file = support.appendingPathComponent("children.json")
    /// Where the list was while only the Qaida used it.
    private static let oldFile = support.appendingPathComponent("QaidaLessons/children.json")

    private init() {
        guard let data = (try? Data(contentsOf: Self.file)) ?? (try? Data(contentsOf: Self.oldFile)) else { return }
        kept = (try? JSONDecoder().decode([Child].self, from: data)) ?? []
        isKept = true
        write()
    }

    /// Whether a child was chosen when the app was last used, so the Qaida page kept then is theirs.
    static var closedOnChild: Bool {
        let defaults = UserDefaults.standard
        return (defaults.string(forKey: "child") ?? defaults.string(forKey: "qaida-child")).flatMap(UUID.init) != nil
    }

    /// The children learning in one place.
    func children(in stage: Child.Stage) -> [Child] { children.filter { $0.places.contains(stage) } }

    func select(_ id: UUID?) {
        guard only == nil else { return }
        selected = id
        UserDefaults.standard.set(id?.uuidString ?? "", forKey: "child")
    }

    func add(_ child: Child) {
        kept.append(child)
        kept.sort { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
        write()
    }

    /// Adds a child, or changes one. A new child is chosen at once.
    func save(_ child: Child) {
        guard Family.canPlan else { return }
        let new = !kept.contains { $0.id == child.id }
        kept.removeAll { $0.id == child.id }
        add(child)
        if new { select(child.id) }
        QaidaLessonStore.shared.renamed(child)
        QuranLessonStore.shared.renamed(child)
    }

    /// Takes a child off the list, with their progress in every practice area.
    func remove(_ child: Child) {
        guard Family.canPlan else { return }
        kept.removeAll { $0.id == child.id }
        write()
        QaidaLessonStore.shared.removed(child)
        QuranLessonStore.shared.removed(child)
        if selected == child.id { select(nil) }
    }

    // MARK: Family

    /// Makes this a child's own device, showing only that child, or with nil a device of its own again.
    func lock(to id: UUID?) {
        guard only != id else { return }
        only = id
        if id == nil { selected = nil }
    }

    /// Takes in children added, changed or removed on another device of the family.
    func merge(_ changed: [Child], removed: Set<UUID>) {
        guard !changed.isEmpty || !removed.isEmpty else { return }
        for child in changed {
            kept.removeAll { $0.id == child.id }
            kept.append(child)
        }
        let gone = kept.filter { removed.contains($0.id) }
        kept.removeAll { removed.contains($0.id) }
        kept.sort { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
        write()
        for child in changed {
            QaidaLessonStore.shared.renamed(child)
            QuranLessonStore.shared.renamed(child)
        }
        for child in gone {
            QaidaLessonStore.shared.removed(child)
            QuranLessonStore.shared.removed(child)
            if selected == child.id { select(nil) }
        }
    }

    private func write() {
        do {
            try FileManager.default.createDirectory(at: Self.support, withIntermediateDirectories: true)
            try JSONEncoder().encode(kept).write(to: Self.file, options: .atomic)
            isKept = true
        } catch {
            // Kept in memory; the next change tries again.
        }
        FamilySync.shared.changed()
    }
}

extension Child {
    /// Short, for buttons and titles.
    var firstName: String { name.split(separator: " ").first.map(String.init) ?? name }
}

/// A son's or daughter's icon; a plain person when neither was chosen.
struct ChildIcon: View {
    let child: Child
    var size: CGFloat = 32

    var body: some View {
        let tint = child.relation?.tint ?? Palette.muted
        Image(systemName: child.relation?.symbol ?? "person.fill")
            .font(.system(size: size * 0.56, weight: .semibold))
            .foregroundStyle(tint)
            .frame(width: size, height: size)
            .background(tint.opacity(0.14), in: Circle())
            .accessibilityLabel(child.relation?.title ?? "")
            .accessibilityHidden(child.relation == nil)
    }
}

/// Son or Daughter, side by side. Tapping the chosen one again clears it.
struct ChildRelationPicker: View {
    @Binding var relation: Child.Relation?

    var body: some View {
        HStack(spacing: 10) {
            ForEach(Child.Relation.allCases) { option in
                let chosen = relation == option
                Button { relation = chosen ? nil : option } label: {
                    Label(option.title, systemImage: option.symbol)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(chosen ? option.tint : Palette.muted)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(chosen ? option.tint.opacity(0.14) : Palette.ink.opacity(0.05), in: RoundedRectangle(cornerRadius: 12))
                        .overlay { if chosen { RoundedRectangle(cornerRadius: 12).strokeBorder(option.tint, lineWidth: 1.5) } }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(chosen ? .isSelected : [])
            }
        }
        .alignmentGuide(.listRowSeparatorLeading) { _ in 0 }
    }
}

/// The children learning with the app, in Settings until a family is set up. Then they are on the Family screen.
struct ChildrenView: View {
    @Environment(AppModel.self) private var model
    @State private var store = ChildStore.shared
    @State private var editing: Child?
    @State private var removing: Child?

    var body: some View {
        Form {
            Section {
                ForEach(store.children) { child in
                    Button { editing = child } label: {
                        HStack(spacing: 12) {
                            ChildIcon(child: child)
                            Text(child.name).foregroundStyle(Palette.ink)
                            Spacer()
                            Text([child.age.map { "Age \($0)" }, child.places.map(\.short).joined(separator: ", ")].compactMap { $0 }.joined(separator: " · "))
                                .font(.subheadline).foregroundStyle(Palette.muted).lineLimit(1)
                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                        }
                        .contentShape(Rectangle())
                    }
                    .accessibilityHint("Edits this child")
                    .swipeActions {
                        Button("Remove") { removing = child }.tint(.red)
                    }
                    .contextMenu {
                        Button { editing = child } label: { Label("Edit", systemImage: "pencil") }
                        Button(role: .destructive) { removing = child } label: { Label("Remove", systemImage: "trash") }
                    }
                }
                Button { editing = Child(name: "") } label: {
                    Label("Add Child", systemImage: "plus.circle.fill").foregroundStyle(Palette.goldDeep)
                }
            } footer: {
                Text("Each child has their own lessons and progress, and can learn in more than one place: the Noorani Qaida, Nazra Quran and Practice Hifz. Swipe a name to remove it.")
            }
        }
        .dauraScreen()
        .navigationTitle("Children")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $editing) { child in
            ChildEditor(child: child) { saved in
                store.save(saved)
                model.showQaidaPage()
            }
        }
        .removeChildAlert($removing) { child in
            store.remove(child)
            model.showQaidaPage()
        }
    }
}

extension AppModel {
    /// The Qaida opens at the page of the child shown, who may have changed.
    func showQaidaPage() {
        let page = QaidaLessonStore.shared.track.page ?? 1
        if qaidaPage != page { rememberQaida(page) }
    }
}

/// Adds a child, or changes one.
struct ChildEditor: View {
    let child: Child
    var onSave: (Child) -> Void
    @State private var name: String
    @State private var age: String
    @State private var relation: Child.Relation?
    /// The places the child learns in.
    @State private var stages: Set<Child.Stage>
    /// Where the child is today in reading the Qur'an, and in memorising it.
    @State private var readSurah: Int
    @State private var readAyah: Int
    @State private var learnSurah: Int
    @State private var learnAyah: Int
    /// Where the child is in the Qaida today.
    @State private var start: String
    private let startBefore: String?
    /// The child as saved, and what comes before the places just set, to offer quizzes on.
    @State private var saved: Child?
    @State private var earlier: [EarlierContent] = []
    @FocusState private var focused: Bool
    @Environment(\.dismiss) private var dismiss

    init(child: Child, onSave: @escaping (Child) -> Void) {
        self.child = child
        self.onSave = onSave
        _name = State(initialValue: child.name)
        _age = State(initialValue: child.age.map(String.init) ?? "")
        _relation = State(initialValue: child.relation)
        _stages = State(initialValue: Set(child.places))
        let reading = QuranLessonStore.shared.track(.nazra, of: child.id), learning = QuranLessonStore.shared.track(.hifz, of: child.id)
        _readSurah = State(initialValue: reading.surah ?? 1)
        _readAyah = State(initialValue: reading.ayah ?? 1)
        _learnSurah = State(initialValue: learning.surah ?? 114)
        _learnAyah = State(initialValue: learning.ayah ?? 1)
        startBefore = QaidaLessonStore.shared.track(of: child.id).start
        _start = State(initialValue: startBefore ?? QaidaBook.all[0].id)
    }

    private var cleanName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var valid: Bool {
        !cleanName.isEmpty && !stages.isEmpty && (age.isEmpty || Int(age).map { (1...120).contains($0) } ?? false)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ChildRelationPicker(relation: $relation)
                    TextField("Full name", text: $name)
                        .textContentType(.name)
                        .textInputAutocapitalization(.words)
                        .autocorrectionDisabled()
                        .focused($focused)
                    TextField("Age (optional)", text: $age).keyboardType(.numberPad)
                } footer: {
                    Text(FamilySession.shared.managesChildren ? "Each child has their own lessons and progress, shared with your family's devices."
                         : "Each child has their own lessons and progress. They stay on this \(Device.name).")
                }
                // One section for each place: its switch, and under it where the child is there today.
                ForEach(Child.Stage.allCases) { stage in
                    let on = stages.contains(stage)
                    Section {
                        Toggle(isOn: Binding(get: { stages.contains(stage) },
                                             set: { on in withAnimation { if on { stages.insert(stage) } else { stages.remove(stage) } } })) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(stage.title)
                                Text(stage == .qaida ? "Learning to read, letter by letter" : stage == .nazra ? "Reading the Qur'an with a reciter" : "Memorising the Qur'an")
                                    .font(.caption).foregroundStyle(Palette.muted)
                            }
                        }
                        .tint(Palette.green)
                        if on {
                            switch stage {
                            case .qaida: QaidaMarkChooser(title: "Today at", selection: $start)
                            case .nazra: QuranPlaceRows(title: "Surah", surah: $readSurah, ayah: $readAyah)
                            case .hifz: QuranPlaceRows(title: "Surah", surah: $learnSurah, ayah: $learnAyah)
                            }
                        }
                    } header: {
                        if stage == .qaida { Text("Learning now") }
                    } footer: {
                        if on {
                            Text(stage == .qaida ? "The first letter or word not learnt yet. Everything before it counts as known. Leave it for a beginner."
                                 : stage == .nazra ? "The first ayah not read yet. Lessons go on from there."
                                 : "The first ayah not memorised yet. Lessons go on from there, towards Al-Fatihah.")
                        } else if stage == .hifz {
                            Text(stages.isEmpty ? "Choose at least one." : "Turn on every one your child is learning. Turning one off keeps what was done there.")
                        }
                    }
                }
            }
            .navigationTitle(child.name.isEmpty ? "Add Child" : "Edit Child")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(child.name.isEmpty ? "Add" : "Save") {
                        var saved = child
                        saved.name = cleanName
                        saved.age = Int(age)
                        saved.relation = relation
                        saved.setPlaces(stages)
                        var moved: Set<Child.Stage> = []
                        // A new child is placed even at the very beginning; for others only a change counts.
                        if stages.contains(.qaida), start != startBefore, startBefore != nil || child.name.isEmpty || start != QaidaBook.all[0].id {
                            QaidaLessonStore.shared.setStart(start, for: saved.id)
                            moved.insert(.qaida)
                        }
                        for (practice, surah, ayah) in [(QuranPractice.nazra, readSurah, readAyah), (.hifz, learnSurah, learnAyah)]
                        where stages.contains(practice == .nazra ? .nazra : .hifz) {
                            let before = QuranLessonStore.shared.track(practice, of: saved.id)
                            if before.surah != surah || before.ayah != ayah {
                                QuranLessonStore.shared.setStart(practice, surah: surah, ayah: ayah, for: saved.id)
                                moved.insert(practice == .nazra ? .nazra : .hifz)
                            }
                        }
                        onSave(saved)
                        self.saved = saved
                        focused = false
                        Task { await offerQuizzes(for: saved, in: moved) }
                    }
                    .disabled(!valid || saved != nil)
                }
            }
            .onAppear { focused = child.name.isEmpty }
            .task { await QuranLessonStore.shared.prepare() }
            .navigationDestination(isPresented: Binding { !earlier.isEmpty } set: { if !$0 { earlier = [] } }) {
                if let saved { EarlierQuizOffer(child: saved, earlier: earlier) { dismiss() } }
            }
        }
    }

    /// A child placed past the beginning of a track is offered a quiz on what comes before; otherwise the sheet closes.
    private func offerQuizzes(for child: Child, in moved: Set<Child.Stage>) async {
        var found: [EarlierContent?] = []
        if moved.contains(.qaida) { found.append(.qaida(before: start)) }
        if moved.contains(.nazra) || moved.contains(.hifz) {
            await QuranLessonStore.shared.prepare()
            if let lines = QuranLessonStore.shared.lines(.nazra) {
                let chapters = MushafModel.shared.text?.chapters ?? []
                if moved.contains(.nazra) { found.append(.quran(.nazra, surah: readSurah, ayah: readAyah, lines: lines, chapters: chapters)) }
                if moved.contains(.hifz) { found.append(.quran(.hifz, surah: learnSurah, ayah: learnAyah, lines: lines, chapters: chapters)) }
            }
        }
        earlier = found.compactMap { $0 }.filter { !$0.isAsked(of: child.id) }
        if earlier.isEmpty { dismiss() }
    }
}

extension View {
    /// Asks before a child is taken off the list.
    func removeChildAlert(_ child: Binding<Child?>, remove: @escaping (Child) -> Void) -> some View {
        alert("Remove \(child.wrappedValue?.name ?? "this child")?",
              isPresented: Binding(get: { child.wrappedValue != nil }, set: { if !$0 { child.wrappedValue = nil } }),
              presenting: child.wrappedValue) { chosen in
            Button("Remove", role: .destructive) { remove(chosen) }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text(FamilySession.shared.managesChildren
                 ? "Their track and progress are deleted for the whole family, and their device is disconnected. Lessons they have not passed yet stay under Myself."
                 : "Their track and progress are deleted. Lessons they have not passed yet stay under Myself.")
        }
    }
}
