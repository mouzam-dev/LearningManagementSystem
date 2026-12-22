import SwiftUI
import VisionKit

// Family: a parent's and the children's devices sharing lessons and results (issue #15). Reached from Settings.

/// Settings → Family.
struct FamilyView: View {
    @State private var session = FamilySession.shared
    @State private var sync = FamilySync.shared
    @State private var overview: FamilyOverview?
    @State private var problem: String?
    @State private var connecting: Child?
    @State private var pairing = false
    @State private var confirmDisconnect = false
    @State private var confirmVideos = false

    var body: some View {
        Form {
            switch session.role {
            case .none: signedOut
            case .parent:
                if session.needsConsent {
                    FamilyConsentSections()
                } else {
                    parent
                }
            case .child(let id): child(id)
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .navigationTitle("Family")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: session.role) { await load() }
        .refreshable { await load() }
        .sheet(item: $connecting) { child in
            NavigationStack { ConnectDeviceView(child: child) }
        }
        .sheet(isPresented: $pairing) {
            NavigationStack { PairDeviceView() }
        }
    }

    private func load() async {
        problem = nil
        switch session.role {
        case .none:
            await session.loadOptions()
        case .parent:
            await session.refresh()
            guard session.isParent, !session.needsConsent else { return }
            await sync.sync()
            do {
                overview = try await session.overview()
            } catch {
                if overview == nil { problem = error.localizedDescription }
            }
        case .child:
            await session.refresh()
            await sync.sync()
        }
    }

    // MARK: Not in a family

    @ViewBuilder private var signedOut: some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                Label("Plan on your phone, practise on theirs", systemImage: "person.2.badge.gearshape.fill")
                    .font(.headline).foregroundStyle(Palette.ink)
                Text("Plan a lesson here and it appears under Today on your child's \(Device.name == "iPad" ? "device" : "iPad or iPhone"). When they finish, you see their score and what they missed.")
                    .font(.subheadline).foregroundStyle(Palette.muted)
                Text("Daura works fully without this. Nothing leaves this \(Device.name) unless you sign in.")
                    .font(.subheadline).foregroundStyle(Palette.muted)
            }
            .padding(.vertical, 4)
        }

        FamilySignInView()

        Section {
            Button { pairing = true } label: {
                FeatureRow(title: "This Is My Child's \(Device.name)", subtitle: "Connect it with the code on a parent's device", symbol: "qrcode.viewfinder", tint: Palette.gold)
            }
        } header: {
            Text("For a child")
        } footer: {
            Text("No email and no password. The \(Device.name) opens as theirs.")
        }
    }

    // MARK: A parent

    @ViewBuilder private var parent: some View {
        let children = ChildStore.shared.children
        Section {
            if children.isEmpty {
                NavigationLink { ChildrenView() } label: {
                    FeatureRow(title: "Add Your Children", subtitle: "Then connect each child's device", symbol: "person.crop.circle.badge.plus", tint: Palette.gold)
                }
            }
            ForEach(children) { child in
                NavigationLink {
                    FamilyChildView(child: child, entry: entry(child), connect: { connecting = child })
                } label: {
                    FamilyChildRow(child: child, entry: entry(child))
                }
            }
        } header: {
            Text("Today")
        } footer: {
            if !children.isEmpty { Text("Add or change children in Settings, under Children.") }
        }

        Section {
            ForEach(session.info?.members ?? []) { member in
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(member.name ?? member.email ?? "Parent").foregroundStyle(Palette.ink)
                        if member.name != nil, let email = member.email { Text(email).font(.footnote).foregroundStyle(Palette.muted) }
                    }
                    Spacer()
                    if member.me { Text("You").foregroundStyle(Palette.muted) }
                }
                .swipeActions {
                    if session.info?.isOwner == true, !member.me {
                        Button("Remove", role: .destructive) { run { try await session.remove(member) } }
                    }
                }
            }
            NavigationLink { FamilyInviteView() } label: { Label("Add Another Parent", systemImage: "person.badge.plus") }
            if (session.info?.members?.count ?? 1) == 1 {
                NavigationLink { FamilyJoinView() } label: { Label("Join a Family With a Code", systemImage: "person.2.circle") }
            }
        } header: {
            Text("Parents")
        } footer: {
            Text("Another parent sees the same children and can plan lessons too.")
        }

        Section {
            Toggle("A Lesson Is Finished", isOn: Binding(get: { session.info?.account?.notifyLessons ?? true }, set: { on in
                if on { FamilyDevice.askForAlerts() }
                run { try await session.setAlerts(lessons: on) }
            }))
            Toggle("Weekly Summary", isOn: Binding(get: { session.info?.account?.notifyWeekly ?? true }, set: { on in
                if on { FamilyDevice.askForAlerts() }
                run { try await session.setAlerts(weekly: on) }
            }))
        } header: {
            Text("Alerts")
        } footer: {
            Text("The weekly summary comes on Sunday evening.")
        }

        Section {
            Toggle("Sync Voice Recording", isOn: Binding(get: { session.recordingsOn }, set: { on in run { try await session.setRecordings(on) } }))
            Toggle("Sync Video Recording", isOn: Binding(get: { session.videosOn }, set: { on in
                if on { confirmVideos = true } else { run { try await session.setVideos(false) } }
            }))
            .alert("Sync your child's videos?", isPresented: $confirmVideos) {
                Button("Sync Videos") { run { try await session.setVideos(true) } }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Camera clips of your child will be kept on Daura's server for 30 days, where only your family's parents and that child's device can get them. Voice recordings are synced with them.")
            }
        } header: {
            Text("Recordings")
        } footer: {
            Text("Off: only scores and what was missed leave a child's device.\n\nVoice: you can listen to their practice and leave a comment. Recordings stay until you delete the attempt or your family's data.\n\nVideo: small copies of the camera clips of Noorani Qaida lessons and quizzes, sent over Wi-Fi and kept on the server for 30 days. Turning either off stops sending; turning voice off also turns video off.")
        }

        Section {
            LabeledContent("Synced", value: status)
            if let email = session.info?.account?.email { LabeledContent("Signed in as", value: email) }
            NavigationLink { FamilyAccountView() } label: { Text("Account and Data") }
        }
    }

    private func entry(_ child: Child) -> FamilyOverview.Entry? {
        overview?.children.first { $0.id.caseInsensitiveCompare(child.id.uuidString) == .orderedSame }
    }

    private var status: String {
        switch sync.status {
        case .syncing: return "Syncing…"
        case .failed(let message): return message
        case .idle:
            if sync.waiting > 0 { return "\(sync.waiting) waiting to send" }
            if let last = sync.lastSynced { return last.formatted(date: .omitted, time: .shortened) }
            return "Not yet"
        }
    }

    // MARK: A child's device

    @ViewBuilder private func child(_ id: UUID) -> some View {
        let name = ChildStore.shared.child?.name ?? session.info?.child?["name"]?.string ?? "your child"
        Section {
            VStack(alignment: .leading, spacing: 8) {
                Label("This is \(name)'s \(Device.name)", systemImage: "checkmark.seal.fill").font(.headline).foregroundStyle(Palette.green)
                Text("Lessons a parent plans appear under Today. Results are sent to the parent when this \(Device.name) is online; practice works without the internet too.")
                    .font(.subheadline).foregroundStyle(Palette.muted)
                if session.recordingsOn {
                    Text(session.videosOn
                        ? "A parent has turned on recordings: the voice recordings of practice, and the camera clips of Noorani Qaida lessons, are sent to them as well."
                        : "A parent has turned on recordings: the voice recordings of practice are sent to them as well.")
                        .font(.subheadline).foregroundStyle(Palette.muted)
                }
            }
            .padding(.vertical, 4)
            LabeledContent("Synced", value: status)
        }
        Section {
            Button("Disconnect This \(Device.name)", role: .destructive) { confirmDisconnect = true }
                .confirmationDialog("Disconnect this \(Device.name)?", isPresented: $confirmDisconnect, titleVisibility: .visible) {
                    Button("Disconnect", role: .destructive) { Task { await session.disconnectThisDevice() } }
                } message: {
                    Text("It stops receiving lessons and sending results. What was practised here stays on it. A parent can connect it again with a new code.")
                }
        } footer: {
            Text("A parent can also disconnect it from their own device, for example if it is lost.")
        }
    }

    private func run(_ work: @escaping () async throws -> Void) {
        problem = nil
        Task {
            do {
                try await work()
            } catch {
                problem = error.localizedDescription
            }
        }
    }
}

// MARK: - Consent

/// What a parent agrees to before anything about a child is kept on the service.
struct FamilyConsentSections: View {
    @State private var session = FamilySession.shared
    @State private var agreed = false
    @State private var working = false
    @State private var problem: String?

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: 12) {
                Text("Before your children's results are shared").font(.headline).foregroundStyle(Palette.ink)
                point("person.text.rectangle", "What is kept", "Each child's name and age as you entered them, the lessons you plan, and their results: when they practised, for how long, their score, and which letters, words or ayat they missed.")
                point("mic.slash", "What is not", "Voice recordings and camera clips stay on the child's device unless you turn them on later. No location, no contacts, no advertising, no tracking.")
                point("lock.shield", "Who sees it", "You, another parent you invite, and each child's own device. Nobody else.")
                point("trash", "Deleting", "You can delete your family's data, or your account, here at any time. It is removed from our servers; backups are gone within 30 days.")
            }
            .padding(.vertical, 6)
        }
        Section {
            Toggle("I am the parent or guardian of these children and agree to their results being kept as described", isOn: $agreed)
                .font(.subheadline)
            Button {
                working = true
                problem = nil
                Task {
                    do {
                        try await session.agree()
                        FamilyDevice.askForAlerts()
                    } catch {
                        problem = error.localizedDescription
                    }
                    working = false
                }
            } label: {
                Text("Agree and Continue").font(.body.weight(.semibold)).frame(maxWidth: .infinity)
            }
            .disabled(!agreed || working)
            if let problem { Text(problem).foregroundStyle(.red) }
        } footer: {
            Text("See the privacy policy in Settings for the details.")
        }
        Section {
            Button("Sign Out") { Task { await session.signOut() } }
        }
    }

    private func point(_ symbol: String, _ title: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: symbol).font(.body).foregroundStyle(Palette.green).frame(width: 26)
            VStack(alignment: .leading, spacing: 2) {
                Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(Palette.ink)
                Text(text).font(.subheadline).foregroundStyle(Palette.muted)
            }
        }
    }
}

// MARK: - A child, for a parent

struct FamilyChildRow: View {
    let child: Child
    let entry: FamilyOverview.Entry?

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: (entry?.today.attempts ?? 0) > 0 ? "checkmark.circle.fill" : "circle")
                .font(.title2).foregroundStyle((entry?.today.attempts ?? 0) > 0 ? Palette.green : Palette.muted)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(child.name).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                Text(summary).font(.footnote).foregroundStyle(Palette.muted)
            }
            Spacer()
            if let streak = entry?.streak, streak > 0 {
                Label("\(streak)", systemImage: "flame.fill").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.gold)
                    .accessibilityLabel("\(streak) day streak")
            }
        }
        .padding(.vertical, 2)
    }

    private var summary: String {
        guard let entry else { return "Not shared yet" }
        guard entry.today.attempts > 0 else {
            return entry.devices == 0 ? "No device connected" : "Has not practised today"
        }
        var parts = ["Practised \(FamilyFormat.minutes(entry.today.seconds))"]
        if let score = entry.today.score { parts.append("\(Int((score * 100).rounded()))%") }
        if entry.today.passed > 0 { parts.append(entry.today.passed == 1 ? "1 lesson passed" : "\(entry.today.passed) lessons passed") }
        return parts.joined(separator: " · ")
    }
}

enum FamilyFormat {
    static func minutes(_ seconds: Double) -> String {
        let minutes = max(1, Int((seconds / 60).rounded()))
        return "\(minutes) min"
    }

    /// A missed item as a person reads it: a letter or word of the Qaida, or an ayah.
    static func missed(_ missed: FamilyOverview.Missed) -> String {
        if missed.kind == "qaida" {
            guard let mark = QaidaBook.mark(missed.item) else { return "Page \(missed.item.split(separator: "-").first ?? "")" }
            return "\(mark.label) · page \(mark.page)"
        }
        let parts = missed.item.split(separator: ":")
        guard parts.count == 2 else { return missed.item }
        return "Surah \(parts[0]), ayah \(parts[1])"
    }
}

/// One child's week, what they missed, and their devices.
struct FamilyChildView: View {
    let child: Child
    let entry: FamilyOverview.Entry?
    var connect: () -> Void
    @State private var session = FamilySession.shared
    @State private var problem: String?

    private var devices: [FamilyInfo.ConnectedDevice] {
        (session.info?.devices ?? []).filter { $0.childId.caseInsensitiveCompare(child.id.uuidString) == .orderedSame }
    }

    var body: some View {
        Form {
            if let entry {
                Section("This Week") {
                    FamilyWeekChart(days: entry.week)
                        .listRowInsets(EdgeInsets(top: 14, leading: 16, bottom: 10, trailing: 16))
                    LabeledContent("Streak", value: entry.streak == 1 ? "1 day" : "\(entry.streak) days")
                    if let last = entry.lastPractisedAt {
                        LabeledContent("Last practised", value: last.formatted(.relative(presentation: .named)))
                    }
                }
                Section {
                    if entry.missed.isEmpty {
                        Text("Nothing missed lately.").foregroundStyle(Palette.muted)
                    }
                    ForEach(entry.missed, id: \.self) { missed in
                        Text(FamilyFormat.missed(missed)).foregroundStyle(Palette.ink)
                    }
                } header: {
                    Text("To Practise Again")
                } footer: {
                    Text("From the last few practices. Each lesson's own results are with the lesson, under Noorani Qaida, Nazra or Hifz.")
                }
            }

            Section {
                ForEach(devices) { device in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(device.name).foregroundStyle(Palette.ink)
                        if let seen = device.lastSeenAt {
                            Text("Last online \(seen.formatted(.relative(presentation: .named)))").font(.footnote).foregroundStyle(Palette.muted)
                        }
                    }
                    .swipeActions {
                        Button("Disconnect", role: .destructive) {
                            Task {
                                do { try await session.disconnect(device) } catch { problem = error.localizedDescription }
                            }
                        }
                    }
                }
                Button(action: connect) { Label("Connect a Device", systemImage: "qrcode") }
            } header: {
                Text("\(child.name)'s Devices")
            } footer: {
                Text(devices.isEmpty ? "Shows a code to scan with \(child.name)'s iPad or iPhone." : "Swipe a device to disconnect it, for example if it is lost. It stops working with your family at once.")
            }

            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .navigationTitle(child.name)
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Minutes practised on each of the last seven days.
struct FamilyWeekChart: View {
    let days: [FamilyOverview.Day]

    var body: some View {
        let most = max(days.map(\.seconds).max() ?? 0, 60)
        HStack(alignment: .bottom, spacing: 8) {
            ForEach(days, id: \.day) { day in
                VStack(spacing: 6) {
                    RoundedRectangle(cornerRadius: 4)
                        .fill(day.seconds > 0 ? Palette.green : Palette.line)
                        .frame(height: day.seconds > 0 ? CGFloat(max(6, 64 * day.seconds / most)) : 3)
                        .frame(maxHeight: 64, alignment: .bottom)
                    Text(letter(day.day)).font(.caption2).foregroundStyle(Palette.muted)
                }
                .frame(maxWidth: .infinity)
                .accessibilityElement()
                .accessibilityLabel("\(day.day): \(day.seconds > 0 ? FamilyFormat.minutes(day.seconds) : "no practice")")
            }
        }
    }

    private func letter(_ day: String) -> String {
        let parts = day.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3, let date = Calendar.current.date(from: DateComponents(year: parts[0], month: parts[1], day: parts[2])) else { return "" }
        return String(date.formatted(.dateTime.weekday(.narrow)))
    }
}

// MARK: - Connecting a device

/// "Connect a device": a QR code and a short code for one child, on the parent's device.
struct ConnectDeviceView: View {
    let child: Child
    @Environment(\.dismiss) private var dismiss
    @State private var session = FamilySession.shared
    @State private var pairing: FamilyPairing?
    @State private var problem: String?
    @State private var connected = false
    @State private var before: Set<String> = []

    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                if connected {
                    Image(systemName: "checkmark.circle.fill").font(.system(size: 72)).foregroundStyle(Palette.green).padding(.top, 40)
                    Text("Connected").font(.title2.weight(.bold)).foregroundStyle(Palette.ink)
                    Text("The device is now \(child.name)'s. Lessons you plan for \(child.name) appear on it under Today.")
                        .font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                } else if let pairing {
                    Text("On \(child.name)'s iPad or iPhone, open Daura, then Settings, Family, and choose \"This Is My Child's Device\". Scan this code, or type the letters.")
                        .font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                    if let image = QRCode.image(pairing.link) {
                        Image(uiImage: image).interpolation(.none).resizable().scaledToFit().frame(maxWidth: 240)
                            .padding(14).background(Color.white, in: RoundedRectangle(cornerRadius: 16))
                            .accessibilityLabel("QR code to connect \(child.name)'s device")
                    }
                    Text(spaced(pairing.code)).font(.system(.title, design: .monospaced).weight(.bold)).foregroundStyle(Palette.ink)
                        .textSelection(.enabled)
                        .accessibilityLabel("Code: \(pairing.code.map(String.init).joined(separator: " "))")
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        let left = Int(pairing.expiresAt.timeIntervalSince(context.date))
                        if left > 0 {
                            Text("Works once, for \(left / 60):\(String(format: "%02d", left % 60))").font(.footnote).foregroundStyle(Palette.muted)
                        } else {
                            Button("Make a New Code") { Task { await make() } }.buttonStyle(.borderedProminent)
                        }
                    }
                } else if let problem {
                    Text(problem).foregroundStyle(.red).multilineTextAlignment(.center).padding(.top, 40)
                    Button("Try Again") { Task { await make() } }.buttonStyle(.borderedProminent)
                } else {
                    ProgressView().padding(60)
                }
            }
            .padding(24)
            .frame(maxWidth: .infinity)
        }
        .background(Palette.canvas)
        .navigationTitle("Connect a Device")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
        }
        .task {
            await make()
            // Until the child's device has used the code.
            while !Task.isCancelled, !connected {
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                await session.refresh()
                if Set(devices).subtracting(before).isEmpty == false { connected = true }
            }
        }
    }

    private var devices: [String] {
        (session.info?.devices ?? []).filter { $0.childId.caseInsensitiveCompare(child.id.uuidString) == .orderedSame }.map(\.id)
    }

    private func make() async {
        problem = nil
        pairing = nil
        before = Set(devices)
        do {
            pairing = try await session.connectCode(for: child.id)
        } catch {
            problem = error.localizedDescription
        }
    }

    private func spaced(_ code: String) -> String {
        code.count == 8 ? "\(code.prefix(4)) \(code.suffix(4))" : code
    }
}

/// On the child's device: scan the parent's code, or type it.
struct PairDeviceView: View {
    /// A code that came with a link, from the Camera app.
    var code: String?
    @Environment(\.dismiss) private var dismiss
    @State private var session = FamilySession.shared
    @State private var typed = ""
    @State private var found: String?
    @State private var working = false
    @State private var problem: String?

    private var canScan: Bool { DataScannerViewController.isSupported && DataScannerViewController.isAvailable }

    var body: some View {
        Form {
            if let found {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Make this \(Device.name) your child's?").font(.headline).foregroundStyle(Palette.ink)
                        Text("It will show only that child. Lessons come from the parent, and results are sent to them: when your child practised, their score, and what they missed. Planning and deleting stay with the parent.")
                            .font(.subheadline).foregroundStyle(Palette.muted)
                    }
                    .padding(.vertical, 4)
                    Button {
                        connect(found)
                    } label: {
                        Text(working ? "Connecting…" : "Connect").font(.body.weight(.semibold)).frame(maxWidth: .infinity)
                    }
                    .disabled(working)
                    Button("Use Another Code") {
                        self.found = nil
                        problem = nil
                    }
                    .disabled(working)
                }
            } else {
                if canScan {
                    Section {
                        CodeScanner { text in
                            if let code = FamilyLink.code(in: text) { found = code }
                        }
                        .frame(height: 260)
                        .listRowInsets(EdgeInsets())
                        .accessibilityLabel("Camera, looking for the code on the parent's device")
                    } footer: {
                        Text("Point the camera at the code on the parent's device: Settings, Family, the child, Connect a Device.")
                    }
                }
                Section {
                    TextField("8 letters and numbers", text: $typed)
                        .textInputAutocapitalization(.characters).autocorrectionDisabled().font(.system(.title3, design: .monospaced))
                    Button("Continue") { found = FamilyLink.code(in: typed) }
                        .disabled(FamilyLink.code(in: typed) == nil)
                } header: {
                    Text(canScan ? "Or type the code" : "Type the code from the parent's device")
                }
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .navigationTitle("Connect to a Parent")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
        }
        .onAppear { if found == nil { found = code } }
    }

    private func connect(_ code: String) {
        working = true
        problem = nil
        Task {
            do {
                try await session.connect(code: code)
                dismiss()
            } catch {
                problem = (error as? FamilyError)?.code == "wrong_code"
                    ? "That code did not work. Codes work once and for a few minutes: ask the parent to make a new one."
                    : error.localizedDescription
                found = nil
            }
            working = false
        }
    }
}

/// The camera, reading QR codes.
private struct CodeScanner: UIViewControllerRepresentable {
    var found: (String) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(found: found) }

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let scanner = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.qr])], isHighlightingEnabled: true)
        scanner.delegate = context.coordinator
        try? scanner.startScanning()
        return scanner
    }

    func updateUIViewController(_ scanner: DataScannerViewController, context: Context) {}

    static func dismantleUIViewController(_ scanner: DataScannerViewController, coordinator: Coordinator) {
        scanner.stopScanning()
    }

    @MainActor final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let found: (String) -> Void

        init(found: @escaping (String) -> Void) { self.found = found }

        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
            for item in addedItems {
                if case .barcode(let barcode) = item, let text = barcode.payloadStringValue { found(text) }
            }
        }
    }
}

// MARK: - A second parent

/// A code for another parent to join with.
struct FamilyInviteView: View {
    @State private var session = FamilySession.shared
    @State private var invite: FamilyInvite?
    @State private var problem: String?

    var body: some View {
        Form {
            Section {
                if let invite {
                    Text(invite.code).font(.system(.title, design: .monospaced).weight(.bold)).foregroundStyle(Palette.ink)
                        .frame(maxWidth: .infinity).padding(.vertical, 10).textSelection(.enabled)
                    ShareLink(item: "Join our family in Daura: sign in under Settings, Family, then choose \"Join a Family With a Code\" and enter \(invite.code).") {
                        Label("Send the Code", systemImage: "square.and.arrow.up")
                    }
                } else if let problem {
                    Text(problem).foregroundStyle(.red)
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            } footer: {
                Text("The other parent signs in on their own device under Settings, Family, then chooses \"Join a Family With a Code\". The code works once, for two days. They will see the children and their results, and can plan lessons.")
            }
        }
        .navigationTitle("Add Another Parent")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            guard invite == nil else { return }
            do { invite = try await session.invite() } catch { problem = error.localizedDescription }
        }
    }
}

struct FamilyJoinView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var session = FamilySession.shared
    @State private var code = ""
    @State private var working = false
    @State private var problem: String?

    var body: some View {
        Form {
            Section {
                TextField("Code from the other parent", text: $code)
                    .textInputAutocapitalization(.characters).autocorrectionDisabled().font(.system(.title3, design: .monospaced))
                Button(working ? "Joining…" : "Join") {
                    working = true
                    problem = nil
                    Task {
                        do {
                            try await session.join(code: code.trimmingCharacters(in: .whitespaces))
                            dismiss()
                        } catch {
                            problem = error.localizedDescription
                        }
                        working = false
                    }
                }
                .disabled(working || code.trimmingCharacters(in: .whitespaces).count < 6)
            } footer: {
                Text("You will see that family's children and their results. Children you added only on this \(Device.name) are added to that family too.")
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .navigationTitle("Join a Family")
        .navigationBarTitleDisplayMode(.inline)
    }
}

// MARK: - Account and data

struct FamilyAccountView: View {
    @State private var session = FamilySession.shared
    @State private var confirmErase = false
    @State private var confirmDelete = false
    @State private var problem: String?
    @State private var done: String?

    var body: some View {
        Form {
            Section {
                Button("Sign Out") { Task { await session.signOut() } }
            } footer: {
                Text("Lessons and results stay on this \(Device.name) and with your family.")
            }

            if session.info?.isOwner == true {
                Section {
                    Button("Delete My Family's Data", role: .destructive) { confirmErase = true }
                        .confirmationDialog("Delete your family's data?", isPresented: $confirmErase, titleVisibility: .visible) {
                            Button("Delete Everything We Keep", role: .destructive) {
                                run("Your family's data was deleted from our servers.") { try await session.deleteFamilyData() }
                            }
                        } message: {
                            Text("Every child, lesson, result and recording kept on our servers is deleted, and the children's devices are disconnected. What is on each device stays on it. This cannot be undone.")
                        }
                } footer: {
                    Text("Removes everything kept for your family from our servers. You stay signed in, and can start again.")
                }
            }

            Section {
                Button("Delete My Account", role: .destructive) { confirmDelete = true }
                    .confirmationDialog("Delete your account?", isPresented: $confirmDelete, titleVisibility: .visible) {
                        Button("Delete Account", role: .destructive) { run(nil) { try await session.deleteAccount() } }
                    } message: {
                        Text(session.info?.isOwner == true
                            ? "Your account and everything kept for your family on our servers are deleted, and the children's devices are disconnected. What is on each device stays on it. This cannot be undone."
                            : "Your account is deleted and you leave the family. The family's data stays with the parent who made it.")
                    }
            }

            if let done { Section { Text(done).foregroundStyle(Palette.green) } }
            if let problem { Section { Text(problem).foregroundStyle(.red) } }
        }
        .navigationTitle("Account and Data")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func run(_ message: String?, _ work: @escaping () async throws -> Void) {
        problem = nil
        done = nil
        Task {
            do {
                try await work()
                done = message
            } catch {
                problem = error.localizedDescription
            }
        }
    }
}

// MARK: - Comments

/// A parent's comments on an attempt: written on the parent's device, read on the child's.
struct FamilyCommentsSection: View {
    let attempt: UUID
    let child: UUID?
    @State private var session = FamilySession.shared
    @State private var comments = FamilyComments.shared
    @State private var text = ""

    var body: some View {
        let list = comments.comments(on: attempt)
        if session.role != .none, let child, session.isParent || !list.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text(session.isParent ? "Your Comments" : "From Your Parent").font(.subheadline.weight(.semibold)).foregroundStyle(Palette.muted)
                ForEach(list) { comment in
                    HStack(alignment: .top) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(comment.body).foregroundStyle(Palette.ink)
                            Text(comment.date.formatted(date: .abbreviated, time: .shortened)).font(.caption).foregroundStyle(Palette.muted)
                        }
                        Spacer()
                        if session.isParent {
                            Button { comments.delete(comment.id) } label: { Image(systemName: "trash") }
                                .buttonStyle(.borderless).tint(.red).accessibilityLabel("Delete comment")
                        }
                    }
                }
                if session.isParent {
                    HStack(alignment: .bottom) {
                        TextField("Write a comment", text: $text, axis: .vertical).lineLimit(1...4).textFieldStyle(.roundedBorder)
                        Button("Send") {
                            comments.save(FamilyComment(attempt: attempt, child: child, body: String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1000))))
                            text = ""
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(Palette.card, in: RoundedRectangle(cornerRadius: 14))
        }
    }
}
