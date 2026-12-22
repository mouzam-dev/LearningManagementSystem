import SwiftUI
import VisionKit

// Account Setup in Settings, and Family behind it: a parent's and the children's devices sharing lessons and results
// (issue #15).

/// Settings → Account Setup: the one home for people. Who uses Daura, where each child practises, the parents and the
/// account (issues #15 and #33). A device shared by a parent and the children needs no account.
struct AccountSetupView: View {
    @Environment(AppModel.self) private var model
    @State private var session = FamilySession.shared
    @State private var sync = FamilySync.shared
    @State private var problem: String?
    @State private var connecting: Child?
    @State private var editing: Child?
    @State private var removing: Child?
    @State private var pairing = false
    @State private var confirmDisconnect = false
    @State private var profiles = Profiles.shared
    @State private var signingIn: SignIn?
    /// The child whose own device is connected once the parent has signed in.
    @State private var next: Child?
    @State private var choosingPIN = false

    /// Why the parent signs in: for a child's own device, or in general.
    private struct SignIn: Identifiable {
        var child: Child?
        let id = UUID()
    }
    @State private var pinFailed = false
    /// "Face ID" or "Touch ID", when it did not work while setting up.
    @State private var biometricsFailed: String?

    var body: some View {
        Form {
            if case .child(let id) = session.role {
                child(id)
            } else {
                people
                if FamilyAPI.isSetUp {
                    if session.managesChildren { parents; account } else { signedOut }
                }
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .dauraScreen()
        .navigationTitle("Account Setup")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: session.role) { await load() }
        .refreshable { await load() }
        .sheet(item: $connecting) { child in
            NavigationStack { ConnectDeviceView(child: child) }
        }
        .sheet(item: $editing) { child in
            ChildEditor(child: child) { saved in
                ChildStore.shared.save(saved)
                model.showQaidaPage()
            }
        }
        .removeChildAlert($removing) { child in
            ChildStore.shared.remove(child)
            model.showQaidaPage()
        }
        .sheet(isPresented: $pairing) {
            NavigationStack { PairDeviceView() }
        }
        .sheet(item: $signingIn, onDismiss: {
            if session.managesChildren, let child = next { connecting = child }
            next = nil
        }) { reason in
            NavigationStack { FamilySignInScreen(child: reason.child) }
        }
        .fullScreenCover(isPresented: $choosingPIN) {
            NewPINView { pin in
                pinFailed = !profiles.turnOn(pin: pin)
                choosingPIN = false
            } cancel: { choosingPIN = false }
        }
        .alert("\(biometricsFailed ?? "Face ID") did not work", isPresented: Binding(get: { biometricsFailed != nil }, set: { if !$0 { biometricsFailed = nil } })) {
            Button("Use Only a PIN") {
                profiles.usesBiometrics = false
                choosingPIN = true
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Nothing was changed. You can try again, or use only a PIN and turn it on later under Myself.")
        }
        .alert("The PIN could not be saved", isPresented: $pinFailed) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Nothing was changed. Try again.")
        }
    }

    /// Face ID first, if it is wanted, so that iOS asks the parent about it now and not at the lock. Then the PIN.
    private func setUpSharing() {
        guard let name = Biometrics.name else {
            choosingPIN = true
            return
        }
        Task {
            if await Biometrics.check() { choosingPIN = true } else { biometricsFailed = name }
        }
    }

    /// Shows the code for a child's own device. That is what needs an account, so this is where signing in comes up.
    private func connect(_ child: Child) {
        if session.managesChildren { connecting = child } else { (next, signingIn) = (child, SignIn(child: child)) }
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
        case .child:
            await session.refresh()
            await sync.sync()
        }
    }

    // MARK: People

    @ViewBuilder private var people: some View {
        let children = ChildStore.shared.children, here = profiles.children
        if !profiles.isTurnedOn, !here.isEmpty {
            Section {
                VStack(alignment: .leading, spacing: 10) {
                    Label("Share this \(Device.name) with your children", systemImage: "person.crop.circle.badge.checkmark")
                        .font(.headline).foregroundStyle(Palette.ink)
                    Text("\(here.map(\.firstName).formatted()) \(here.count == 1 ? "opens" : "each open") their own lessons with a tap. Planning stays with you, behind \(Biometrics.name.map { "\($0) or " } ?? "")a PIN.")
                        .font(.subheadline).foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 4)
                BiometricsToggle()
                Button(action: setUpSharing) {
                    Text(Biometrics.name.map { "Set Up \($0) and PIN" } ?? "Choose a PIN").font(.body.weight(.semibold)).frame(maxWidth: .infinity)
                }
            } footer: {
                Text("Remember the PIN: without it\(Biometrics.name.map { " or \($0)" } ?? ""), the only way back is to delete Daura and install it again, which loses what is only on this \(Device.name).")
            }
        }

        Section {
            if profiles.childID == nil {
                NavigationLink { ProfileSettingsView() } label: { myself }
            } else {
                myself // opened from a child's profile, for one visit
            }
            ForEach(children) { child in
                NavigationLink {
                    FamilyChildView(opened: child, connect: { connect(child) })
                } label: {
                    FamilyChildRow(child: child, devices: session.info?.devices(of: child.id) ?? [])
                }
                .swipeActions {
                    Button("Remove") { removing = child }.tint(.red)
                    Button("Edit") { editing = child }.tint(Palette.goldDeep)
                }
                .contextMenu {
                    Button { editing = child } label: { Label("Edit", systemImage: "pencil") }
                    Button(role: .destructive) { removing = child } label: { Label("Remove", systemImage: "trash") }
                }
            }
            Button { editing = Child(name: "") } label: {
                HStack(spacing: 12) {
                    Image(systemName: "plus").font(.body.weight(.semibold)).frame(width: 40, height: 40)
                        .background(Palette.goldDeep.opacity(0.12), in: Circle()).accessibilityHidden(true)
                    Text("Add Child").font(.body.weight(.medium))
                }
                .foregroundStyle(Palette.goldDeep)
            }
        } header: {
            Text("People")
        } footer: {
            Text(children.isEmpty ? "Each child has their own lessons and progress." : "Open a name to choose where they practise. Swipe it to edit or remove.")
        }
    }

    private var myself: some View {
        HStack(spacing: 12) {
            Image(systemName: "person.fill").font(.title3).foregroundStyle(Palette.green)
                .frame(width: 40, height: 40).background(Palette.green.opacity(0.12), in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text("Myself").font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                Text(profiles.isTurnedOn ? "This \(Device.name) · \(Biometrics.name.map { "\($0) or PIN" } ?? "PIN")" : "This \(Device.name)")
                    .font(.footnote).foregroundStyle(Palette.muted)
            }
        }
        .padding(.vertical, 2)
    }

    // MARK: No account

    @ViewBuilder private var signedOut: some View {
        Section {
            Button { signingIn = SignIn() } label: {
                FeatureRow(title: session.needsConsent ? "One More Step" : "Sign In",
                           subtitle: session.needsConsent ? "Before your children's results are shared" : "For a child's own device, or another parent",
                           symbol: "person.2.badge.gearshape.fill", tint: Palette.green)
            }
        } header: {
            Text("Account")
        } footer: {
            Text("Daura works fully without an account. Nothing leaves this \(Device.name) unless you sign in.")
        }

        // A device already shared is not one child's.
        if session.role == .none, !profiles.isTurnedOn {
            Section {
                Button { pairing = true } label: {
                    FeatureRow(title: "This Is My Child's \(Device.name)", subtitle: "Connect it with the code on a parent's device", symbol: "qrcode.viewfinder", tint: Palette.gold)
                }
            } footer: {
                Text("No email and no password. The \(Device.name) opens as theirs.")
            }
        }
    }

    // MARK: Signed in

    private var parents: some View {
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
    }

    private var account: some View {
        Section("Account") {
            NavigationLink { FamilyAlertsView() } label: { Label("Alerts and Recordings", systemImage: "bell.badge") }
            NavigationLink { FamilyAccountView() } label: { Label("Account and Data", systemImage: "person.text.rectangle") }
            if let email = session.info?.account?.email { LabeledContent("Signed in as", value: email) }
            LabeledContent("Synced", value: status)
        }
    }

    private var status: String {
        switch sync.status {
        case .syncing: return "Syncing…"
        case .failed(let message): return message
        case .idle:
            if sync.waiting > 0 { return "\(sync.waiting) waiting to send" }
            if sync.transferring { return "Syncing recordings…" }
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
            if sync.lastSynced == nil, sync.status == .syncing {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Getting \(name)'s lessons…").foregroundStyle(Palette.muted)
                }
            } else {
                LabeledContent("Synced", value: status)
            }
        }
        Section {
            Button("Disconnect This \(Device.name)", role: .destructive) { confirmDisconnect = true }
                .alert("Disconnect this \(Device.name)?", isPresented: $confirmDisconnect) {
                    Button("Cancel", role: .cancel) {}
                    Button("Disconnect", role: .destructive) { Task { await session.disconnectThisDevice() } }
                } message: {
                    Text("Lessons stop arriving and results are no longer sent. What was practised here stays on this \(Device.name).\n\nA parent can connect it again with a new code.")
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

// MARK: - Signing in

/// Signing in, and then the parent's consent. It closes by itself once both are done.
struct FamilySignInScreen: View {
    /// The child whose own device is to be connected, if that is why.
    var child: Child?
    @Environment(\.dismiss) private var dismiss
    @State private var session = FamilySession.shared

    var body: some View {
        Form {
            if session.needsConsent {
                FamilyConsentSections()
            } else {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(child.map { "To send lessons to \($0.firstName)'s own device, sign in first" } ?? "Plan here, practise on another device")
                            .font(.headline).foregroundStyle(Palette.ink)
                        Text("Plan a lesson here and it appears on your child's iPad or iPhone. When they finish, you see their score and what they missed. Another parent can plan too.")
                            .font(.subheadline).foregroundStyle(Palette.muted)
                    }
                    .padding(.vertical, 4)
                }
                FamilySignInView()
            }
        }
        .dauraScreen()
        .navigationTitle(session.needsConsent ? "One More Step" : "Sign In")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
        }
        .task { if session.role == .none { await session.loadOptions() } }
        .onChange(of: session.managesChildren) { _, done in if done { dismiss() } }
    }
}

// MARK: - Alerts and recordings

struct FamilyAlertsView: View {
    @State private var session = FamilySession.shared
    @State private var confirmVideos = false
    @State private var problem: String?

    var body: some View {
        Form {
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
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }
        }
        .dauraScreen()
        .navigationTitle("Alerts and Recordings")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func run(_ work: @escaping () async throws -> Void) {
        problem = nil
        Task {
            do { try await work() } catch { problem = error.localizedDescription }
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

/// Who the child is, what they are learning, and the kind of device they have connected.
struct FamilyChildRow: View {
    let child: Child
    let devices: [FamilyInfo.ConnectedDevice]

    var body: some View {
        HStack(spacing: 12) {
            ChildIcon(child: child, size: 40)
            VStack(alignment: .leading, spacing: 2) {
                Text(child.name).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                Text(([place] + child.places.map(\.short)).joined(separator: " · "))
                    .font(.footnote).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 8)
            if devices.contains(where: { $0.platform != "iPadOS" }) { icon("iphone", "iPhone connected") }
            if devices.contains(where: { $0.platform == "iPadOS" }) { icon("ipad", "iPad connected") }
        }
        .padding(.vertical, 2)
    }

    /// Where the child practises.
    private var place: String {
        guard let device = devices.first else { return "This \(Device.name)" }
        return device.platform == "iPadOS" ? "Own iPad" : "Own iPhone"
    }

    private func icon(_ symbol: String, _ label: String) -> some View {
        Image(systemName: symbol).font(.title3).foregroundStyle(Palette.green).accessibilityLabel(label)
    }
}

/// How one child is set up: who they are, where they are in each track, and their devices.
struct FamilyChildView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    /// As it was when the page opened; `child` follows changes made since.
    let opened: Child
    var connect: () -> Void
    @State private var session = FamilySession.shared
    @State private var problem: String?
    @State private var editing: Child?
    @State private var removingChild: Child?
    @State private var removing: FamilyInfo.ConnectedDevice?
    @State private var bringingBack = false
    @State private var returning = false
    /// The device being removed, until the service has answered.
    @State private var working: String?

    private var child: Child { ChildStore.shared.children.first { $0.id == opened.id } ?? opened }
    private var devices: [FamilyInfo.ConnectedDevice] { session.info?.devices(of: child.id) ?? [] }

    var body: some View {
        Form {
            Section {
                HStack(spacing: 14) {
                    ChildIcon(child: child, size: 48)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(child.name).font(.headline).foregroundStyle(Palette.ink)
                        Text([child.age.map { "Age \($0)" } ?? "Age not set", child.relation?.title].compactMap { $0 }.joined(separator: " · "))
                            .font(.subheadline).foregroundStyle(Palette.muted)
                    }
                }
                .padding(.vertical, 4)
            }
            Section("Learning Now") {
                ForEach(child.places) { stage in
                    LabeledContent(stage.title) { Text(place(in: stage)).multilineTextAlignment(.trailing) }
                }
            }
            Section {
                Button { if !devices.isEmpty { bringingBack = true } } label: {
                    HStack {
                        Label("This \(Device.name)", systemImage: Device.name == "iPad" ? "ipad" : "iphone").foregroundStyle(Palette.ink)
                        Spacer()
                        if returning { ProgressView() } else if devices.isEmpty {
                            Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(Palette.green)
                        }
                    }
                }
                .disabled(returning)
                .accessibilityAddTraits(devices.isEmpty ? .isSelected : [])
                ForEach(devices) { device in row(device) }
                // One device at a time: the one that is connected is removed before another takes its place.
                if devices.isEmpty, FamilyAPI.isSetUp {
                    Button(action: connect) { Label("Their Own Device", systemImage: "qrcode").foregroundStyle(Palette.ink) }
                        .accessibilityHint("Shows a code to connect it")
                }
            } header: {
                Text("Where \(child.firstName) Practises")
            } footer: {
                Text(devices.isEmpty ? "Their own device shows only \(child.firstName)'s lessons, and sends you the results. Nothing is lost when you change this."
                     : "\(child.firstName) uses their own device. Choose this \(Device.name) to have them practise here instead.")
            }
            if let problem {
                Section { Text(problem).foregroundStyle(.red) }
            }

            Section {
                Button("Remove Child", role: .destructive) { removingChild = child }
            }
        }
        .navigationTitle(child.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) { Button("Edit") { editing = child } }
        }
        .sheet(item: $editing) { child in
            ChildEditor(child: child) { saved in
                ChildStore.shared.save(saved)
                model.showQaidaPage()
            }
        }
        .removeChildAlert($removingChild) { child in
            ChildStore.shared.remove(child)
            model.showQaidaPage()
            dismiss()
        }
        .alert("Have \(child.firstName) practise on this \(Device.name)?", isPresented: $bringingBack) {
            Button("Use This \(Device.name)") { bringBack() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("\(devices.map(\.name).formatted()) is disconnected from \(child.firstName). Lessons and results already sent are here; anything not sent yet stays on it.")
        }
        .task { if session.isParent { await session.refresh() } }
        .task { await QuranLessonStore.shared.prepare() } // the names of the surahs
        .refreshable { if session.isParent { await session.refresh() } }
        .dauraScreen()
        .alert("Disconnect \(removing?.name ?? "this device")?", isPresented: Binding { removing != nil } set: { if !$0 { removing = nil } },
               presenting: removing) { device in
            Button("Disconnect", role: .destructive) { remove(device) }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("It stops receiving \(child.firstName)'s lessons and sending results, and goes back to being a device of its own. You can connect it again with a new code.")
        }
    }

    /// Where the child is today in one track.
    private func place(in stage: Child.Stage) -> String {
        guard let practice = stage.practice else {
            let all = QaidaBook.all, mark = all[min(QaidaLessonStore.shared.position(of: child.id), all.count - 1)]
            let lesson = QaidaBook.lessons.first { $0.number == QaidaBook.number(of: mark) }
            return ["Page \(mark.page)", lesson?.english].compactMap { $0 }.joined(separator: " · ")
        }
        let store = QuranLessonStore.shared
        guard let lines = store.lines(practice) else { return "…" }
        let here = store.position(practice, of: child.id), surah = lines.surahs[here]
        let name = MushafModel.shared.text?.chapters.first { $0.id == surah }?.name ?? "Surah \(surah)"
        return "\(name) · Ayah \(lines.ayahs[here])"
    }

    /// Laid out as the child at the top of the page: a round icon, then the name with what is known below it.
    private func row(_ device: FamilyInfo.ConnectedDevice) -> some View {
        HStack(spacing: 14) {
            Image(systemName: device.platform == "iPadOS" ? "ipad" : "iphone")
                .font(.system(size: 22, weight: .medium)).foregroundStyle(Palette.green)
                .frame(width: 48, height: 48)
                .background(Palette.green.opacity(0.12), in: Circle())
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 3) {
                Text(device.name).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                Text("Connected\(device.connectedAt.map { " since \($0.formatted(.dateTime.day().month(.abbreviated)))" } ?? "")")
                    .font(.footnote).foregroundStyle(Palette.green)
                if let seen = device.lastSeenAt {
                    Text(seen.timeIntervalSinceNow > -60 ? "Online just now" : "Last online \(seen.formatted(.relative(presentation: .named)))")
                        .font(.footnote).foregroundStyle(Palette.muted)
                }
            }
            .accessibilityElement(children: .combine)
            Spacer(minLength: 8)
            if working == device.id {
                ProgressView().frame(width: 44, height: 44)
            } else {
                Button { removing = device } label: {
                    DisconnectIcon().frame(width: 44, height: 44).contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .accessibilityLabel("Disconnect \(device.name)")
            }
        }
        .padding(.vertical, 4)
    }

    /// A link with a line through it. The ready-made symbol like it is Apple's for Personal Hotspot only.
    private struct DisconnectIcon: View {
        var body: some View {
            Image(systemName: "link").font(.system(size: 19, weight: .semibold))
                .overlay {
                    ZStack {
                        Capsule().frame(width: 6, height: 27).blendMode(.destinationOut)
                        Capsule().frame(width: 2.2, height: 27)
                    }
                    .rotationEffect(.degrees(-45))
                }
                .compositingGroup()
                .foregroundStyle(.red)
        }
    }

    /// The child moves to this device: what they had of their own is disconnected.
    private func bringBack() {
        problem = nil
        returning = true
        Task {
            for device in devices {
                do { try await session.disconnect(device) } catch {
                    if case .server(404, _, _)? = error as? FamilyError { await session.refresh() } else {
                        problem = error.localizedDescription
                        break
                    }
                }
            }
            returning = false
        }
    }

    private func remove(_ device: FamilyInfo.ConnectedDevice) {
        problem = nil
        working = device.id
        Task {
            do { try await session.disconnect(device) } catch {
                // Gone already, such as when the child's device left on its own: show what is so now.
                if case .server(404, _, _)? = error as? FamilyError { await session.refresh() } else { problem = error.localizedDescription }
            }
            working = nil
        }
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
                    Text("On \(child.name)'s iPad or iPhone, open Daura, then Settings, Account Setup, and choose \"This Is My Child's iPad\" (or iPhone). Scan this code, or type the letters.")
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
            // Long enough to read, then back to the child, where the device is listed.
            guard connected else { return }
            UIAccessibility.post(notification: .announcement, argument: "Connected")
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            if !Task.isCancelled { dismiss() }
        }
    }

    private var devices: [String] {
        (session.info?.devices(of: child.id) ?? []).map(\.id)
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
    /// The code of a link, which waits for a yes: a link can come from anywhere.
    @State private var found: String?
    @State private var working = false
    @State private var problem: String?
    /// The last code that was tried, so that neither the camera nor the field tries it over and over.
    @State private var tried: String?
    /// A code that could not be checked, to try again.
    @State private var again: String?
    @State private var typing = false

    private var canScan: Bool { DataScannerViewController.isSupported && DataScannerViewController.isAvailable }

    var body: some View {
        Form {
            if let found {
                Section {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Make this \(Device.name) your child's?").font(.headline).foregroundStyle(Palette.ink)
                        Text(Self.meaning)
                            .font(.subheadline).foregroundStyle(Palette.muted)
                    }
                    .padding(.vertical, 4)
                    Button {
                        connect(found)
                    } label: {
                        HStack(spacing: 8) {
                            if working { ProgressView() }
                            Text(working ? "Connecting…" : "Connect").font(.body.weight(.semibold))
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .disabled(working)
                    Button("Use Another Code") {
                        self.found = nil
                        problem = nil
                    }
                    .disabled(working)
                }
            } else {
                if canScan, !working {
                    Section {
                        CodeScanner { text in
                            if let code = FamilyLink.code(in: text), code != tried { connect(code) }
                        }
                        .frame(height: 260)
                        .listRowInsets(EdgeInsets())
                        .accessibilityLabel("Camera, looking for the code on the parent's device")
                    } footer: {
                        Text("Point the camera at the code on the parent's device: Settings, Account Setup, the child, Their Own Device.")
                    }
                }
                Section {
                    HStack {
                        CodeField(text: $typed, typing: typing, enabled: !working)
                        if working { ProgressView() }
                    }
                    .onChange(of: typed) { _, new in
                        if let code = FamilyLink.code(in: new) {
                            if code != tried { connect(code) }
                        } else {
                            tried = nil
                            if !new.isEmpty { (problem, again) = (nil, nil) }
                        }
                    }
                } header: {
                    Text(canScan ? "Or type the code" : "Type the code from the parent's device")
                } footer: {
                    Text(working ? "Checking the code…" : "It connects by itself once the code is complete. \(Self.meaning)")
                }
            }
            if let problem {
                Section {
                    Text(problem).foregroundStyle(.red)
                    // The code may be fine: it was the connection that failed.
                    if let again { Button("Try Again") { connect(again) } }
                }
            }
        }
        .navigationTitle("Connect to a Parent")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
        }
        .onAppear {
            if found == nil { found = code }
            if found == nil, !canScan { typing = true }
        }
    }

    private static var meaning: String {
        "This \(Device.name) will show only that child. Lessons come from the parent, and results are sent to them: when your child practised, their score, and what they missed. Planning and deleting stay with the parent."
    }

    private func connect(_ code: String) {
        guard !working else { return }
        working = true
        tried = code
        typing = false
        again = nil
        problem = nil
        Task {
            do {
                try await session.connect(code: code)
                dismiss()
            } catch {
                let wrong = (error as? FamilyError)?.code == "wrong_code"
                problem = wrong
                    ? "That code did not work. Codes work once and for a few minutes: ask the parent to make a new one."
                    : error.localizedDescription
                again = wrong ? nil : code
                found = nil
                working = false
                typing = !typed.isEmpty
            }
            working = false
        }
    }
}

/// The code as it is typed. Each key is tidied before it lands, which a SwiftUI field cannot do: it loses letters
/// when its text is changed during fast typing.
private struct CodeField: UIViewRepresentable {
    @Binding var text: String
    /// Turning true brings up the keyboard.
    var typing: Bool
    var enabled: Bool

    func makeCoordinator() -> Coordinator { Coordinator(self) }

    func makeUIView(context: Context) -> UITextField {
        let field = UITextField()
        field.placeholder = "8 letters and numbers"
        field.font = UIFontMetrics(forTextStyle: .title3).scaledFont(for: .monospacedSystemFont(ofSize: 20, weight: .regular))
        field.adjustsFontForContentSizeCategory = true
        field.autocapitalizationType = .allCharacters
        field.autocorrectionType = .no
        field.spellCheckingType = .no
        field.keyboardType = .asciiCapable
        field.returnKeyType = .done
        field.delegate = context.coordinator
        field.setContentHuggingPriority(.required, for: .vertical)
        field.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return field
    }

    func updateUIView(_ field: UITextField, context: Context) {
        context.coordinator.view = self
        if field.text != text { field.text = text }
        field.isEnabled = enabled
        guard typing != context.coordinator.typing else { return }
        context.coordinator.typing = typing
        if typing { Task { field.becomeFirstResponder() } }
    }

    @MainActor final class Coordinator: NSObject, UITextFieldDelegate {
        var view: CodeField
        var typing = false

        init(_ view: CodeField) { self.view = view }

        func textField(_ field: UITextField, shouldChangeCharactersIn range: NSRange, replacementString string: String) -> Bool {
            let old = field.text ?? ""
            guard let changed = Range(range, in: old) else { return false }
            let tidy = FamilyLink.spaced(old.replacingCharacters(in: changed, with: string), was: old)
            // The cursor stays after the letter that was typed, also in the middle of the code.
            let left = FamilyLink.spaced(old[..<changed.lowerBound] + string, was: changed.upperBound == old.endIndex ? old : "").count
            field.text = tidy
            if let place = field.position(from: field.beginningOfDocument, offset: min(left, tidy.count)) {
                field.selectedTextRange = field.textRange(from: place, to: place)
            }
            view.text = tidy
            return false
        }

        func textFieldShouldReturn(_ field: UITextField) -> Bool {
            field.resignFirstResponder()
            return false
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
                    ShareLink(item: "Join our family in Daura: sign in under Settings, Account Setup, then choose \"Join a Family With a Code\" and enter \(invite.code).") {
                        Label("Send the Code", systemImage: "square.and.arrow.up")
                    }
                } else if let problem {
                    Text(problem).foregroundStyle(.red)
                } else {
                    ProgressView().frame(maxWidth: .infinity)
                }
            } footer: {
                Text("The other parent signs in on their own device under Settings, Account Setup, then chooses \"Join a Family With a Code\". The code works once, for two days. They will see the children and their results, and can plan lessons.")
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
                        .alert("Delete your family's data?", isPresented: $confirmErase) {
                            Button("Cancel", role: .cancel) {}
                            Button("Delete Data", role: .destructive) {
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
                    .alert("Delete your account?", isPresented: $confirmDelete) {
                        Button("Cancel", role: .cancel) {}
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
