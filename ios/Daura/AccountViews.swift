import AVKit
import SwiftUI

struct AccountView: View {
    @Environment(AppModel.self) private var model
    @Environment(\.dismiss) private var dismiss
    @State private var email = ""
    @State private var password = ""
    @State private var first = ""
    @State private var last = ""
    @State private var registering = false
    @State private var busy = false
    @State private var confirmSignOut = false
    @FocusState private var focus: Field?

    private enum Field { case first, last, email, password }

    private var canSubmit: Bool {
        !busy && email.contains("@") && password.count >= 6 && (!registering || (!first.isEmpty && !last.isEmpty))
    }

    var body: some View {
        NavigationStack {
            Form {
                if let user = model.user {
                    Section {
                        HStack(spacing: 14) {
                            Text(String(user.firstName.prefix(1)) + String(user.lastName.prefix(1)))
                                .font(.title2.weight(.bold))
                                .foregroundStyle(.white)
                                .frame(width: 60, height: 60)
                                .background(Palette.green.gradient, in: Circle())
                            VStack(alignment: .leading, spacing: 3) {
                                Text("\(user.firstName) \(user.lastName)").font(.headline)
                                Text(user.email).font(.subheadline).foregroundStyle(Palette.muted)
                                Badge(text: user.role, tint: Palette.green)
                            }
                        }
                        .padding(.vertical, 6)
                    }
                    if user.role == "Student" {
                        Section {
                            NavigationLink { MyCoursesView() } label: {
                                FeatureRow(title: "My courses", subtitle: nil, symbol: "graduationcap.fill", tint: .indigo)
                            }
                        }
                    }
                    Section {
                        Button("Sign Out", role: .destructive) { confirmSignOut = true }
                    }
                } else {
                    Section {
                        VStack(spacing: 10) {
                            Image(systemName: "person.crop.circle.badge.checkmark")
                                .font(.system(size: 52))
                                .foregroundStyle(Palette.green)
                                .symbolRenderingMode(.hierarchical)
                            Text(registering ? "Create a student account" : "Sign in to Daura-e-Ilmiyah")
                                .font(.title3.weight(.bold))
                                .multilineTextAlignment(.center)
                            Text("An account is only for school courses and Learn Arabic. Everything else works without one.")
                                .font(.subheadline)
                                .foregroundStyle(Palette.muted)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .listRowBackground(Color.clear)
                    }

                    Section {
                        Picker("Mode", selection: $registering.animation()) {
                            Text("Sign In").tag(false)
                            Text("Create Account").tag(true)
                        }
                        .pickerStyle(.segmented)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                    }

                    Section {
                        if registering {
                            TextField("First name", text: $first)
                                .textContentType(.givenName)
                                .focused($focus, equals: .first)
                                .submitLabel(.next)
                            TextField("Last name", text: $last)
                                .textContentType(.familyName)
                                .focused($focus, equals: .last)
                                .submitLabel(.next)
                        }
                        TextField("Email", text: $email)
                            .textContentType(.username)
                            .keyboardType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .focused($focus, equals: .email)
                            .submitLabel(.next)
                        SecureField("Password", text: $password)
                            .textContentType(registering ? .newPassword : .password)
                            .focused($focus, equals: .password)
                            .submitLabel(.go)
                    } footer: {
                        if let error = model.authError {
                            Label(error, systemImage: "exclamationmark.circle.fill").foregroundStyle(.red)
                        } else if registering {
                            Text("The school approves new accounts before you can sign in.")
                        }
                    }
                    .onSubmit(next)

                    Section {
                        Button(action: submit) {
                            HStack {
                                Spacer()
                                if busy { ProgressView().tint(.white) } else {
                                    Text(registering ? "Create Account" : "Sign In").fontWeight(.semibold)
                                }
                                Spacer()
                            }
                            .padding(.vertical, 6)
                        }
                        .primaryActionStyle()
                        .disabled(!canSubmit)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                    }
                }
            }
            .dauraScreen()
            .navigationTitle("Account")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
            .confirmationDialog("Sign out of Daura?", isPresented: $confirmSignOut, titleVisibility: .visible) {
                Button("Sign Out", role: .destructive) {
                    model.signOut()
                    dismiss()
                }
            }
        }
    }

    private func next() {
        switch focus {
        case .first: focus = .last
        case .last: focus = .email
        case .email: focus = .password
        default: if canSubmit { submit() }
        }
    }

    private func submit() {
        busy = true
        focus = nil
        Task {
            if registering {
                await model.register(first: first, last: last, email: email, password: password)
            } else {
                await model.login(email: email, password: password)
            }
            busy = false
            if model.isSignedIn { dismiss() }
        }
    }
}

struct CoursesView: View {
    @State private var courses: [PublicCourse] = []
    @State private var error: String?

    var body: some View {
        List(courses) { course in
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Badge(text: course.category, tint: Palette.green)
                    Spacer()
                    Label("\(course.enrolledCount)", systemImage: "person.2.fill")
                        .font(.caption)
                        .foregroundStyle(Palette.muted)
                        .accessibilityLabel("\(course.enrolledCount) enrolled")
                }
                Text(course.title).font(.headline)
                Text(course.description).font(.subheadline).foregroundStyle(Palette.muted).lineLimit(3)
                Label(course.teacherName, systemImage: "person.crop.circle")
                    .font(.footnote)
                    .foregroundStyle(Palette.muted)
            }
            .padding(.vertical, 6)
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle("Courses")
        .overlay {
            if let error, courses.isEmpty {
                ContentUnavailableView("Courses unavailable", systemImage: "wifi.slash", description: Text(error))
            } else if courses.isEmpty {
                ProgressView()
            }
        }
        .task {
            do {
                let page: Paged<PublicCourse> = try await APIClient().get(API.url("public/courses", query: ["pageSize": "30"]))
                courses = page.items
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct MyCoursesView: View {
    @Environment(AppModel.self) private var model
    @State private var dashboard: StudentDashboard?
    @State private var error: String?

    var body: some View {
        List {
            if let dashboard {
                Section {
                    HStack(spacing: 16) {
                        Gauge(value: min(100, max(0, dashboard.overallProgress)), in: 0...100) {
                            EmptyView()
                        } currentValueLabel: {
                            Text("\(Int(dashboard.overallProgress))%").font(.caption.weight(.bold))
                        }
                        .gaugeStyle(.accessoryCircularCapacity)
                        .tint(Palette.green)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(dashboard.completedCourses) of \(dashboard.totalCourses) complete").font(.headline)
                            Text("Overall progress").font(.subheadline).foregroundStyle(Palette.muted)
                        }
                    }
                    .padding(.vertical, 6)
                }
                Section("Enrolled") {
                    ForEach(dashboard.enrolledCourses) { course in
                        NavigationLink {
                            CourseDetailView(courseId: course.courseId)
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(course.title).font(.body.weight(.semibold))
                                    if course.isCompleted {
                                        Image(systemName: "checkmark.seal.fill").foregroundStyle(Palette.green)
                                    }
                                }
                                Text(course.teacherName).font(.footnote).foregroundStyle(Palette.muted)
                                ProgressView(value: min(100, max(0, course.progressPercentage)), total: 100).tint(Palette.green)
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .overlay {
            if dashboard == nil {
                if let error {
                    ContentUnavailableView("Courses unavailable", systemImage: "exclamationmark.triangle", description: Text(error))
                } else {
                    ProgressView()
                }
            }
        }
        .navigationTitle("My Courses")
        .task {
            do {
                dashboard = try await model.client.get(API.url("student/dashboard"))
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct CourseDetailView: View {
    @Environment(AppModel.self) private var model
    let courseId: UUID
    @State private var course: CourseDetail?
    @State private var error: String?

    var body: some View {
        List {
            if let course {
                Section {
                    Text(course.description)
                    Label(course.teacherName, systemImage: "person.crop.circle").foregroundStyle(Palette.muted)
                }
                ForEach(course.modules) { module in
                    Section(module.title) {
                        ForEach(Array(module.lessons.enumerated()), id: \.element.lessonId) { index, lesson in
                            NavigationLink {
                                LessonView(lessonId: lesson.lessonId)
                            } label: {
                                HStack(spacing: 12) {
                                    Text("\(index + 1)")
                                        .font(.footnote.weight(.bold).monospacedDigit())
                                        .foregroundStyle(Palette.green)
                                        .frame(width: 26, height: 26)
                                        .background(Palette.green.opacity(0.14), in: Circle())
                                    Text(lesson.title)
                                }
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .overlay {
            if course == nil {
                if let error {
                    ContentUnavailableView("Course unavailable", systemImage: "exclamationmark.triangle", description: Text(error))
                } else {
                    ProgressView()
                }
            }
        }
        .navigationTitle(course?.title ?? "Course")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            do {
                course = try await model.client.get(API.url("student/courses/\(courseId.uuidString)"))
            } catch {
                self.error = error.localizedDescription
            }
        }
    }
}

struct LessonView: View {
    @Environment(AppModel.self) private var model
    let lessonId: UUID
    @State private var lesson: LessonDetail?
    @State private var error: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                if let lesson {
                    Text(lesson.title).font(.title.weight(.bold))
                    if let raw = lesson.videoUrl, let url = URL(string: raw) {
                        VideoPlayer(player: AVPlayer(url: url))
                            .aspectRatio(16 / 9, contentMode: .fit)
                            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    }
                    if let body = lesson.body {
                        Text(stripHTML(body))
                            .font(.body)
                            .lineSpacing(4)
                            .textSelection(.enabled)
                    }
                    if let raw = lesson.documentUrl, let url = absolute(raw) {
                        Link(destination: url) {
                            Label("Open Document", systemImage: "doc.text")
                                .frame(maxWidth: .infinity)
                        }
                        .secondaryActionStyle()
                        .controlSize(.large)
                    }
                } else if let error {
                    ContentUnavailableView("Lesson unavailable", systemImage: "exclamationmark.triangle", description: Text(error))
                } else {
                    LoadingState(text: "Opening the lesson…").padding(.top, 80)
                }
            }
            .padding()
        }
        .dauraScreen()
        .navigationTitle("Lesson")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            do {
                lesson = try await model.client.get(API.url("student/lessons/\(lessonId.uuidString)"))
            } catch {
                self.error = error.localizedDescription
            }
        }
    }

    private func absolute(_ raw: String) -> URL? {
        if raw.hasPrefix("http") { return URL(string: raw) }
        return URL(string: raw, relativeTo: API.origin)
    }
}

struct ArabicBooksView: View {
    @Environment(AppModel.self) private var model
    @State private var books: [ArabicBook] = []
    @State private var error: String?
    @State private var showAccount = false

    var body: some View {
        Group {
            if !model.isSignedIn {
                ContentUnavailableView {
                    Label("Learn Arabic", systemImage: "character.book.closed.fill")
                } description: {
                    Text("The Arabic course is part of Daura-e-Ilmiyah. Sign in with your school account to start, and your progress is saved.")
                } actions: {
                    Button("Sign In") { showAccount = true }.primaryActionStyle()
                }
            } else if let error {
                ContentUnavailableView {
                    Label("Arabic course unavailable", systemImage: "wifi.slash")
                } description: {
                    Text(error)
                } actions: {
                    Button("Try Again") { Task { await load() } }
                }
            } else if books.isEmpty {
                LoadingState(text: "Loading the course…")
            } else {
                List {
                    ForEach(books) { book in
                        Section("Book \(book.n)") {
                            ForEach(Array(book.units.enumerated()), id: \.offset) { index, unit in
                                NavigationLink {
                                    ArabicUnitView(unit: unit)
                                } label: {
                                    HStack(spacing: 12) {
                                        Text("\(index + 1)")
                                            .font(.footnote.weight(.bold).monospacedDigit())
                                            .foregroundStyle(.white)
                                            .frame(width: 28, height: 28)
                                            .background(Color.blue.gradient, in: Circle())
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(unit.title.en).font(.body.weight(.medium))
                                            ArabicLabel(unit.title.ar, size: 16, relativeTo: .subheadline).foregroundStyle(Palette.muted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .listStyle(.insetGrouped)
            }
        }
        .dauraScreen()
        .navigationTitle("Learn Arabic")
        .sheet(isPresented: $showAccount) { AccountView() }
        .task(id: model.token) { await load() }
    }

    private func load() async {
        guard model.isSignedIn else { return }
        do {
            books = try await model.client.get(API.url("arabic/catalog"))
            error = nil
        } catch {
            self.error = error.localizedDescription
        }
    }
}

struct ArabicUnitView: View {
    let unit: ArabicUnit

    var body: some View {
        List(unit.lessons) { lesson in
            NavigationLink {
                ArabicLessonView(lesson: lesson)
            } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Lesson \(lesson.n)").font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                    Text(lesson.title.en).font(.body.weight(.medium))
                    ArabicLabel(lesson.title.ar, size: 16, relativeTo: .subheadline).foregroundStyle(Palette.muted)
                }
                .padding(.vertical, 2)
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .navigationTitle(unit.title.en)
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct ArabicLessonView: View {
    let lesson: ArabicLesson
    @State private var player: AVPlayer?
    @State private var answers: [Int: Int] = [:]

    var body: some View {
        List {
            Section {
                Text(lesson.intro.en)
                ArabicLabel(lesson.intro.ar, size: 19).frame(maxWidth: .infinity, alignment: .trailing)
            }
            Section("Dialogue") {
                ForEach(Array(lesson.dialogue.enumerated()), id: \.offset) { _, line in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(line.who).font(.caption.weight(.semibold)).foregroundStyle(Palette.goldDeep)
                            Spacer()
                            if let au = line.au {
                                Button { play(au) } label: {
                                    Image(systemName: "play.circle.fill").font(.title2)
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("Play line")
                            }
                        }
                        ArabicVerseText(line.ar, size: 22, relativeTo: .title3)
                        Text(line.tr).font(.subheadline).italic().foregroundStyle(Palette.muted)
                        Text(line.en)
                    }
                    .padding(.vertical, 4)
                }
            }
            Section("Words") {
                ForEach(Array(lesson.vocab.enumerated()), id: \.offset) { _, word in
                    HStack {
                        VStack(alignment: .leading) {
                            Text(word.en).font(.headline)
                            Text(word.tr).font(.caption).foregroundStyle(Palette.muted)
                        }
                        Spacer()
                        ArabicLabel(word.ar, size: 21, relativeTo: .title3)
                        if let au = word.au {
                            Button { play(au) } label: { Image(systemName: "speaker.wave.2.fill") }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("Play \(word.en)")
                        }
                    }
                }
            }
            if !lesson.quiz.isEmpty {
                Section("Quiz") {
                    ForEach(Array(lesson.quiz.enumerated()), id: \.offset) { index, quiz in
                        VStack(alignment: .leading, spacing: 6) {
                            Text(quiz.q.en).font(.headline)
                            ForEach(Array(quiz.options.enumerated()), id: \.offset) { option, text in
                                Button {
                                    answers[index] = option
                                } label: {
                                    HStack {
                                        Text(text).foregroundStyle(Palette.ink)
                                        Spacer()
                                        if answers[index] == option {
                                            Image(systemName: option == quiz.answer ? "checkmark.circle.fill" : "xmark.circle")
                                                .foregroundStyle(option == quiz.answer ? Palette.green : .red)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .dauraScreen()
        .sensoryFeedback(.selection, trigger: answers)
        .navigationTitle(lesson.title.en)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func play(_ file: String) {
        let url = API.origin.appending(path: "learn-arabic/audio/\(file)")
        player = AVPlayer(url: url)
        player?.play()
    }
}
