import SwiftUI

// The screens of profiles on one device (issue #33): who is using the app, the parent's check, and the settings.

// MARK: - The profile screen

/// Shown in place of the app until somebody is chosen.
struct ProfilesScreen: View {
    @State private var profiles = Profiles.shared
    @State private var asking = false
    @State private var passed = false

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                VStack(spacing: 6) {
                    Text("Daura").font(.title3.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    Text("Who is using Daura?").font(.largeTitle.weight(.bold)).foregroundStyle(Palette.ink)
                        .multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                }
                .padding(.top, 48)
                .padding(.bottom, 18)

                if let notice = profiles.notice {
                    Label(notice, systemImage: "info.circle.fill")
                        .font(.subheadline).foregroundStyle(Palette.muted)
                        .card(padding: 14)
                }

                Button { asking = true } label: {
                    row(title: "Myself", subtitle: Biometrics.name.map { "\($0) or PIN" } ?? "PIN", trailing: "lock.fill") {
                        Image(systemName: "person.fill")
                            .font(.system(size: 26, weight: .semibold)).foregroundStyle(Palette.green)
                            .frame(width: 52, height: 52)
                            .background(Palette.green.opacity(0.14), in: Circle())
                            .accessibilityHidden(true)
                    }
                }
                ForEach(profiles.children) { child in
                    Button { profiles.open(child) } label: {
                        row(title: child.name, subtitle: child.places.map(\.short).joined(separator: ", "), trailing: "chevron.right") {
                            ChildIcon(child: child, size: 52)
                        }
                    }
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 20)
            .padding(.bottom, 32)
            .frame(maxWidth: 480)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Palette.canvas.ignoresSafeArea())
        // Opened only once the check has left the screen, so that nothing is shown on top of it as it goes.
        .fullScreenCover(isPresented: $asking, onDismiss: { if passed { profiles.openMyself() } }) {
            ParentGate { passed = true; asking = false } cancel: { asking = false }
        }
    }

    private func row(title: String, subtitle: String, trailing: String, @ViewBuilder icon: () -> some View) -> some View {
        HStack(spacing: 16) {
            icon()
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.title3.weight(.semibold)).foregroundStyle(Palette.ink)
                Text(subtitle).font(.subheadline).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 8)
            Image(systemName: trailing).font(.subheadline.weight(.semibold)).foregroundStyle(.tertiary).accessibilityHidden(true)
        }
        .card(padding: 16)
        .contentShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - The parent's check

/// Face ID or Touch ID first, with the PIN to fall back on.
struct ParentGate: View {
    var title = "Parent's PIN"
    var success: () -> Void
    var cancel: () -> Void
    @State private var problem: String?
    @State private var waiting = ProfilePIN.waiting
    @State private var checking = false
    @State private var biometrics = Biometrics.name
    /// Face ID was started by itself; after that it is the button's.
    @State private var offered = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        NavigationStack {
            PINPad(title: title,
                   message: waiting.map { "Too many tries. Try again in \($0 < 60 ? "\($0) s" : "\(($0 + 59) / 60) min")." } ?? problem,
                   isWrong: waiting != nil || problem != nil,
                   isEnabled: waiting == nil) { pin in
                if ProfilePIN.check(pin) {
                    success()
                } else {
                    problem = "That is not the PIN."
                    waiting = ProfilePIN.waiting
                }
            } extra: {
                if let biometrics {
                    Button { useBiometrics() } label: {
                        Image(systemName: Biometrics.symbol).font(.title).frame(maxWidth: .infinity, minHeight: 64).contentShape(Rectangle())
                    }
                    .disabled(checking)
                    .accessibilityLabel("Use \(biometrics)")
                }
            }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: cancel) } }
        }
        .tint(Palette.green)
        .onChange(of: scenePhase, initial: true) { _, phase in
            // Once, and only when the app is in front: iOS refuses it while a link or an alert is still opening Daura.
            guard phase == .active, !offered, biometrics != nil else { return }
            offered = true
            useBiometrics()
        }
        .task {
            // Counts the wait down.
            while !Task.isCancelled {
                try? await Task.sleep(for: .seconds(1))
                let now = ProfilePIN.waiting
                if waiting != nil, now == nil { problem = nil }
                waiting = now
            }
        }
    }

    private func useBiometrics() {
        guard !checking else { return }
        checking = true
        Task {
            let passed = await Biometrics.check()
            checking = false
            if passed { success() }
        }
    }
}

/// Four dots and the digits. `done` gets each PIN as its last digit is typed, and the dots empty again.
struct PINPad<Extra: View>: View {
    let title: String
    var message: String?
    var isWrong = false
    var isEnabled = true
    var done: (String) -> Void
    @ViewBuilder var extra: Extra
    @State private var typed = ""

    var body: some View {
        ScrollView {
            VStack(spacing: 28) {
                Text(title).font(.title2.weight(.bold)).foregroundStyle(Palette.ink)
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                HStack(spacing: 20) {
                    ForEach(0..<ProfilePIN.length, id: \.self) { index in
                        Circle().fill(index < typed.count ? Palette.green : .clear)
                            .strokeBorder(index < typed.count ? Palette.green : Palette.muted, lineWidth: 1.5)
                            .frame(width: 16, height: 16)
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("\(typed.count) of \(ProfilePIN.length) digits entered")
                Text(message ?? " ").font(.subheadline).foregroundStyle(isWrong ? .red : Palette.muted)
                    .multilineTextAlignment(.center)
                    .fixedSize(horizontal: false, vertical: true)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 14), count: 3), spacing: 14) {
                    ForEach(1...9, id: \.self) { key($0) }
                    ZStack { Color.clear.frame(height: 64); extra }
                    key(0)
                    Button { if !typed.isEmpty { typed.removeLast() } } label: {
                        Image(systemName: "delete.left").font(.title2).frame(maxWidth: .infinity, minHeight: 64).contentShape(Rectangle())
                    }
                    .disabled(typed.isEmpty)
                    .accessibilityLabel("Delete")
                }
                .buttonStyle(.plain)
                .foregroundStyle(Palette.ink)
            }
            .padding(24)
            .frame(maxWidth: 360)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .background(Palette.canvas.ignoresSafeArea())
        .onChange(of: message) { _, new in if let new, isWrong { UIAccessibility.post(notification: .announcement, argument: new) } }
        .sensoryFeedback(.selection, trigger: typed.count)
    }

    private func key(_ digit: Int) -> some View {
        Button {
            guard typed.count < ProfilePIN.length else { return }
            typed.append(String(digit))
            guard typed.count == ProfilePIN.length else { return }
            // Long enough to see the last dot fill.
            Task {
                try? await Task.sleep(for: .milliseconds(120))
                let pin = typed
                typed = ""
                done(pin)
            }
        } label: {
            Text("\(digit)").font(.title.weight(.medium))
                .frame(maxWidth: .infinity, minHeight: 64)
                .background(Palette.card, in: Capsule())
                .contentShape(Capsule())
        }
        .disabled(!isEnabled)
        .opacity(isEnabled ? 1 : 0.4)
    }
}

/// Whether Face ID or Touch ID opens Myself. Shown on every device that has it, with the reason when it cannot be used.
struct BiometricsToggle: View {
    @State private var profiles = Profiles.shared
    @State private var checking = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        // Read again when the parent comes back from the device's Settings.
        let _ = scenePhase
        let device = Biometrics.device
        if let name = device.name {
            Toggle(isOn: Binding(get: { profiles.usesBiometrics && device.isReady }, set: turn)) {
                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Use \(name)").foregroundStyle(Palette.ink)
                        if !device.isReady {
                            Text("Turn it on for Daura in the \(Device.name)'s Settings first.").font(.footnote).foregroundStyle(Palette.muted)
                        }
                    }
                } icon: { Image(systemName: Biometrics.symbol).foregroundStyle(Palette.green) }
            }
            .tint(Palette.green)
            .disabled(!device.isReady || checking)
        }
    }

    /// Once Myself is locked, it has to work before it counts. While setting up, that is checked before the PIN.
    private func turn(on: Bool) {
        guard on, profiles.isTurnedOn else {
            profiles.usesBiometrics = on
            return
        }
        checking = true
        Task {
            profiles.usesBiometrics = await Biometrics.check()
            checking = false
        }
    }
}

/// Chooses a PIN and types it again.
struct NewPINView: View {
    var chosen: (String) -> Void
    var cancel: () -> Void
    @State private var first: String?
    @State private var differed = false

    var body: some View {
        NavigationStack {
            PINPad(title: first == nil ? "Choose a PIN" : "Type it again",
                   message: differed ? "The two were not the same. Start again." : "4 digits your children do not know.\(Biometrics.name.map { " For when \($0) does not work." } ?? "")",
                   isWrong: differed) { pin in
                guard let first else {
                    first = pin
                    differed = false
                    return
                }
                if pin == first { chosen(pin) } else { (self.first, differed) = (nil, true) }
            } extra: { EmptyView() }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: cancel) } }
        }
        .tint(Palette.green)
    }
}

// MARK: - Locked settings

/// A setting that is the parent's, opened from a child's profile: the check, then the setting, for this visit only.
enum LockedSetting: String, Identifiable {
    case account, lessonSetup, checking
    var id: String { rawValue }
}

struct LockedSettingView: View {
    let setting: LockedSetting
    @State private var profiles = Profiles.shared
    @State private var opened = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        Group {
            if profiles.isVisiting {
                NavigationStack {
                    content
                        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
                }
            } else {
                ParentGate {
                    opened = true
                    profiles.beginVisit()
                } cancel: { dismiss() }
            }
        }
        .tint(Palette.green)
        // Too long away: the visit is over.
        .onChange(of: profiles.isVisiting) { _, now in if opened, !now { dismiss() } }
        .onDisappear { profiles.endVisit() }
    }

    @ViewBuilder private var content: some View {
        switch setting {
        case .account: AccountSetupView()
        case .lessonSetup: QaidaDefaultsView()
        case .checking: TajweedRulesView()
        }
    }
}

// MARK: - Switching

/// The way back to the profile screen on the Learn screen, with the name of who is using the app.
struct SwitchProfileButton: View {
    @State private var profiles = Profiles.shared

    var body: some View {
        if profiles.isOn {
            let child = profiles.isMyself ? nil : ChildStore.shared.child
            let name = profiles.isMyself ? "Myself" : child?.firstName ?? "Profile"
            Button { profiles.choose() } label: { label(name, symbol: child?.relation?.symbol ?? "person.fill") }
                .accessibilityLabel("\(name). Switch profile")
        }
    }

    private func label(_ name: String, symbol: String) -> some View {
        // Not a Label: a toolbar would show only its icon.
        HStack(spacing: 6) {
            Image(systemName: symbol)
            Text(name).lineLimit(1)
        }
        .font(.subheadline.weight(.semibold))
        .padding(.horizontal, 4)
    }
}

/// At the top of Settings: who is using the app, and switching.
struct ProfileSection: View {
    @State private var profiles = Profiles.shared

    var body: some View {
        if profiles.isOn {
            Section("Profile") {
                if let id = profiles.childID, let child = ChildStore.shared.all.first(where: { $0.id == id }) {
                    HStack(spacing: 14) {
                        ChildIcon(child: child, size: 34)
                        Text(child.name).font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    }
                } else {
                    FeatureRow(title: "Myself", subtitle: nil, symbol: "person.fill", tint: Palette.green)
                }
                Button { profiles.choose() } label: {
                    HStack(spacing: 14) {
                        Image(systemName: "person.2.fill").frame(width: 34, height: 34).accessibilityHidden(true)
                        Text("Switch Profile")
                    }
                }
            }
        }
    }
}

// MARK: - Settings

/// Settings → Account Setup → Myself: sharing this device, and the PIN. Not from a child's profile.
struct ProfileSettingsView: View {
    private enum Sheet: String, Identifiable {
        case newPIN, turnOff, checkForPIN, changePIN
        var id: String { rawValue }
    }

    @State private var profiles = Profiles.shared
    @State private var sheet: Sheet?
    /// What follows once the sheet has closed.
    @State private var next: Sheet?
    @State private var failed = false

    var body: some View {
        Form {
            Section {
                Toggle("Share With My Children", isOn: Binding(get: { profiles.isTurnedOn }, set: { sheet = $0 ? .newPIN : .turnOff }))
                    .tint(Palette.green)
                    .disabled(!profiles.isTurnedOn && profiles.children.isEmpty)
                BiometricsToggle()
                if profiles.isTurnedOn {
                    Button("Change PIN") { sheet = .checkForPIN }
                }
            } footer: {
                Text(profiles.children.isEmpty
                     ? "First add a child who practises on this \(Device.name), in Account Setup."
                     : "For a parent and children sharing this \(Device.name). Daura asks who is using it. A child opens their own lessons with a tap and cannot plan, change or delete them. Myself opens with \(Biometrics.name.map { "\($0) or your PIN" } ?? "your PIN").")
            }
            if !profiles.children.isEmpty {
                Section {
                    ForEach(profiles.children) { child in
                        HStack(spacing: 12) {
                            ChildIcon(child: child)
                            Text(child.name).foregroundStyle(Palette.ink)
                        }
                    }
                } header: {
                    Text("On this \(Device.name)")
                } footer: {
                    if ChildStore.shared.all.count > profiles.children.count { Text("A child with a device of their own is not listed.") }
                }
            }
            Section {
                Label("If you forget the PIN\(Biometrics.name.map { " and \($0) does not work" } ?? ""), the only way back is to delete Daura and install it again. Lessons and results that are only on this \(Device.name) are then lost.", systemImage: "exclamationmark.triangle.fill")
                    .font(.subheadline).foregroundStyle(Palette.muted)
            } footer: {
                Text("This keeps children out of your planning. It does not stop them leaving or deleting the app.")
            }
        }
        .dauraScreen()
        .navigationTitle("Myself")
        .navigationBarTitleDisplayMode(.inline)
        .fullScreenCover(item: $sheet, onDismiss: {
            sheet = next
            next = nil
        }) { shown in
            switch shown {
            case .newPIN: NewPINView { failed = !profiles.turnOn(pin: $0); sheet = nil } cancel: { sheet = nil }
            case .changePIN: NewPINView { failed = !ProfilePIN.set($0); sheet = nil } cancel: { sheet = nil }
            case .turnOff: ParentGate { profiles.turnOff(); sheet = nil } cancel: { sheet = nil }
            case .checkForPIN: ParentGate(title: "Your PIN now") { next = .changePIN; sheet = nil } cancel: { sheet = nil }
            }
        }
        .alert("The PIN could not be saved", isPresented: $failed) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Nothing was changed. Try again.")
        }
    }
}

// MARK: - A finished lesson, from an alert

/// The lesson behind "Sara finished a lesson". It may still be on its way from the other device.
struct FinishedLessonView: View {
    let result: FamilyAlerts.Result
    @State private var fetched = false
    @Environment(\.dismiss) private var dismiss

    private var isHere: Bool {
        result.isQaida ? QaidaLessonStore.shared.lesson(result.lesson) != nil : QuranLessonStore.shared.lesson(result.lesson) != nil
    }

    var body: some View {
        NavigationStack {
            Group {
                if !fetched {
                    ProgressView("Getting the result…")
                } else if !isHere {
                    ContentUnavailableView("Not here yet", systemImage: "arrow.triangle.2.circlepath", description: Text("The result has not reached this \(Device.name). Try again when you are online."))
                } else if result.isQaida {
                    QaidaLessonDetailView(id: result.lesson)
                } else {
                    QuranLessonDetailView(id: result.lesson)
                }
            }
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .tint(Palette.green)
        .task {
            await QuranLessonStore.shared.prepare()
            await FamilySync.shared.sync()
            fetched = true
        }
    }
}
