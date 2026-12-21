import SwiftUI

/// A child learning with the app. Practice areas keep their own results, under the child's id.
struct Child: Codable, Hashable, Identifiable {
    var id = UUID()
    var name: String
    var age: Int?
    var relation: Relation?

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

    /// By name.
    private(set) var children: [Child] = []
    /// The app always opens on "Myself".
    private var selected: UUID?
    /// Whether a list was ever saved on this device.
    private(set) var isKept = false

    /// The child practising; nil for practice without one.
    var child: Child? { children.first { $0.id == selected } }

    private static let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
    private static let file = support.appendingPathComponent("children.json")
    /// Where the list was while only the Qaida used it.
    private static let oldFile = support.appendingPathComponent("QaidaLessons/children.json")

    private init() {
        guard let data = (try? Data(contentsOf: Self.file)) ?? (try? Data(contentsOf: Self.oldFile)) else { return }
        children = (try? JSONDecoder().decode([Child].self, from: data)) ?? []
        isKept = true
        write()
    }

    /// Whether a child was chosen when the app was last used, so the Qaida page kept then is theirs.
    static var closedOnChild: Bool {
        let defaults = UserDefaults.standard
        return (defaults.string(forKey: "child") ?? defaults.string(forKey: "qaida-child")).flatMap(UUID.init) != nil
    }

    func select(_ id: UUID?) {
        selected = id
        UserDefaults.standard.set(id?.uuidString ?? "", forKey: "child")
    }

    func add(_ child: Child) {
        children.append(child)
        children.sort { $0.name.localizedStandardCompare($1.name) == .orderedAscending }
        write()
    }

    /// Adds a child, or changes one. A new child is chosen at once.
    func save(_ child: Child) {
        let new = !children.contains { $0.id == child.id }
        children.removeAll { $0.id == child.id }
        add(child)
        if new { select(child.id) }
        QaidaLessonStore.shared.renamed(child)
    }

    /// Takes a child off the list, with their progress in every practice area.
    func remove(_ child: Child) {
        children.removeAll { $0.id == child.id }
        write()
        QaidaLessonStore.shared.removed(child)
        if selected == child.id { select(nil) }
    }

    private func write() {
        do {
            try FileManager.default.createDirectory(at: Self.support, withIntermediateDirectories: true)
            try JSONEncoder().encode(children).write(to: Self.file, options: .atomic)
            isKept = true
        } catch {
            // Kept in memory; the next change tries again.
        }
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

/// The children learning with the app, in Settings.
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
                            if let age = child.age { Text("Age \(age)").foregroundStyle(Palette.muted) }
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
                Text("Each child has their own lessons and progress. Switch between them at the top of the Noorani Qaida screen. Swipe a name to remove it.")
            }
        }
        .dauraScreen()
        .navigationTitle("Children")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $editing) { child in
            ChildEditor(child: child) { saved in
                store.save(saved)
                showPage()
            }
        }
        .removeChildAlert($removing) { child in
            store.remove(child)
            showPage()
        }
    }

    /// The Qaida opens at the page of the child shown, who may have changed.
    private func showPage() {
        let page = QaidaLessonStore.shared.track.page ?? 1
        if model.qaidaPage != page { model.rememberQaida(page) }
    }
}

/// Adds a child, or changes one.
struct ChildEditor: View {
    let child: Child
    var onSave: (Child) -> Void
    @State private var name: String
    @State private var age: String
    @State private var relation: Child.Relation?
    /// Where the child is in the Qaida today.
    @State private var start: String
    private let startBefore: String?
    @FocusState private var focused: Bool
    @Environment(\.dismiss) private var dismiss

    init(child: Child, onSave: @escaping (Child) -> Void) {
        self.child = child
        self.onSave = onSave
        _name = State(initialValue: child.name)
        _age = State(initialValue: child.age.map(String.init) ?? "")
        _relation = State(initialValue: child.relation)
        startBefore = QaidaLessonStore.shared.track(of: child.id).start
        _start = State(initialValue: startBefore ?? QaidaBook.all[0].id)
    }

    private var cleanName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var valid: Bool { !cleanName.isEmpty && (age.isEmpty || Int(age).map { (1...120).contains($0) } ?? false) }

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
                    Text("Each child has their own lessons and progress. They stay on this \(Device.name).")
                }
                Section {
                    QaidaMarkChooser(title: "Today at", selection: $start)
                } header: {
                    Text("Where in the Noorani Qaida?")
                } footer: {
                    Text("The first letter or word not learnt yet. Everything before it counts as known, and lessons go on from there. Leave it for a beginner.")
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
                        // A new child is placed even at the very beginning; for others only a change counts.
                        if start != startBefore, startBefore != nil || child.name.isEmpty || start != QaidaBook.all[0].id {
                            QaidaLessonStore.shared.setStart(start, for: saved.id)
                        }
                        onSave(saved)
                        dismiss()
                    }
                    .disabled(!valid)
                }
            }
            .onAppear { focused = true }
        }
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
            Text("Their track and progress are deleted. Lessons they have not passed yet stay under Myself.")
        }
    }
}
