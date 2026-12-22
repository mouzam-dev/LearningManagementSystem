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

                Button { profiles.isLocked ? (asking = true) : profiles.openMyself() } label: {
                    row(title: parentName ?? "Myself - Parent", subtitle: parentName == nil ? nil : "Myself - Parent", trailing: profiles.isLocked ? "lock.fill" : "chevron.right") {
                        Image(systemName: "person.fill")
                            .font(.system(size: 26, weight: .semibold)).foregroundStyle(Palette.green)
                            .frame(width: 52, height: 52)
                            .background(Palette.green.opacity(0.14), in: Circle())
                            .accessibilityHidden(true)
                    }
                }
                .accessibilityHint(profiles.isLocked ? "Opens with \(Biometrics.lock)" : "")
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

    /// The full name on the parent's account. nil without an account, or one made with an email that has no name.
    private var parentName: String? {
        guard let name = FamilySession.shared.info?.account?.name, !name.isEmpty else { return nil }
        return name
    }

    private func row(title: String, subtitle: String?, trailing: String, @ViewBuilder icon: () -> some View) -> some View {
        HStack(spacing: 16) {
            icon()
            VStack(alignment: .leading, spacing: 3) {
                Text(title).font(.title3.weight(.semibold)).foregroundStyle(Palette.ink)
                if let subtitle { Text(subtitle).font(.subheadline).foregroundStyle(Palette.muted) }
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

/// Face ID or Touch ID, started by itself, and this is what is behind it. It lets everyone by when the lock is off.
struct ParentGate: View {
    var success: () -> Void
    var cancel: () -> Void
    @State private var problem: String?
    @State private var checking = false
    /// The check was started by itself; after that it is the button's.
    @State private var offered = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        NavigationStack {
            VStack(spacing: 20) {
                Image(systemName: Biometrics.symbol)
                    .font(.system(size: 56)).foregroundStyle(Palette.green).accessibilityHidden(true)
                Text("For parents").font(.title2.weight(.bold)).foregroundStyle(Palette.ink)
                    .accessibilityAddTraits(.isHeader)
                Button(action: check) {
                    Text("Unlock").font(.body.weight(.semibold)).frame(maxWidth: 220, minHeight: 34)
                }
                .buttonStyle(.borderedProminent)
                .disabled(checking)
                if let problem {
                    Text(problem).font(.subheadline).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                }
            }
            .opacity(Profiles.shared.isLocked ? 1 : 0)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Palette.canvas.ignoresSafeArea())
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel", action: cancel) } }
        }
        .tint(Palette.green)
        .onChange(of: scenePhase, initial: true) { _, phase in
            // Once, and only when the app is in front: iOS refuses it while a link or an alert is still opening Daura.
            guard phase == .active, !offered else { return }
            offered = true
            check()
        }
    }

    private func check() {
        guard !checking else { return }
        checking = true
        problem = nil
        Task {
            let passed = Profiles.shared.isLocked ? await Biometrics.check() : true
            checking = false
            if passed {
                success()
            } else if !Biometrics.hasPasscode {
                problem = "Set a passcode in this \(Device.name)'s Settings first, then come back."
            }
        }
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

/// In Account Setup: one switch shares this device with the children, and a second locks the parent's part.
struct SharingSection: View {
    @State private var profiles = Profiles.shared
    @State private var turningOff = false
    @State private var checking = false
    @State private var needsPasscode = false
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        // Read again when the parent comes back from the device's Settings.
        let _ = scenePhase
        Section {
            Toggle(isOn: Binding(get: { profiles.isTurnedOn }, set: { $0 ? profiles.turnOn() : (turningOff = true) })) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Share With My Children").font(.body.weight(.medium)).foregroundStyle(Palette.ink)
                    Text("Each child opens their own lessons with a tap")
                        .font(.footnote).foregroundStyle(Palette.muted)
                }
            }
            .tint(Palette.green)
            .disabled(checking)
            .fullScreenCover(isPresented: $turningOff) {
                ParentGate { profiles.turnOff(); turningOff = false } cancel: { turningOff = false }
            }
            .alert("Set a passcode first", isPresented: $needsPasscode) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("The lock uses Face ID, Touch ID or the passcode. Set one up in this \(Device.name)'s Settings, then turn this on.")
            }
            if profiles.isTurnedOn {
                Toggle(isOn: Binding(get: { profiles.isLocked }, set: setLocked)) {
                    Text("Use \(Biometrics.lock)").foregroundStyle(Palette.ink)
                }
                .tint(Palette.green)
                .disabled(checking)
            }
        } footer: {
            Text(footer)
        }
    }

    private var footer: String {
        guard profiles.isTurnedOn else { return "Daura asks who is using it. You plan the lessons in Myself." }
        guard profiles.isLocked else {
            return "Anyone can open any profile, Myself too, and plan or delete lessons there. Turn on \(Biometrics.lock) to keep Myself to you."
        }
        return "Planning stays with you, behind \(Biometrics.lock)." + (Biometrics.name.map { " If \($0) does not work, this \(Device.name)'s passcode opens it, so keep the passcode from your children." } ?? " Keep it from your children.")
    }

    /// Off needs the parent, so that a child cannot do it. On needs it too, so that iOS asks about Face ID here and not
    /// at the lock.
    private func setLocked(_ locked: Bool) {
        afterCheck { profiles.setLocked(locked) }
    }

    private func afterCheck(_ work: @escaping () -> Void) {
        guard Biometrics.hasPasscode else {
            needsPasscode = true
            return
        }
        checking = true
        Task {
            if await Biometrics.check() { work() }
            checking = false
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
