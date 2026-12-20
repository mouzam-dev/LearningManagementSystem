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

    var body: some View {
        NavigationStack {
            Form {
                if let user = model.user {
                    Section {
                        Text("\(user.firstName) \(user.lastName)").font(.headline)
                        Text(user.email)
                        Text(user.role).foregroundStyle(Palette.muted)
                    }
                    if user.role == "Student" {
                        NavigationLink("My courses") { MyCoursesView() }
                    }
                    Button("Sign out", role: .destructive) {
                        model.signOut()
                        dismiss()
                    }
                } else {
                    Section(registering ? "Create a student account" : "Sign in") {
                        if registering {
                            TextField("First name", text: $first)
                            TextField("Last name", text: $last)
                        }
                        TextField("Email", text: $email)
                            .textInputAutocapitalization(.never)
                            .keyboardType(.emailAddress)
                        SecureField("Password", text: $password)
                    }
                    if let error = model.authError {
                        Text(error).foregroundStyle(.red)
                    }
                    Button(registering ? "Register" : "Sign in") {
                        busy = true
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
                    .disabled(busy || email.isEmpty || password.isEmpty)
                    Button(registering ? "I already have an account" : "Create an account") {
                        registering.toggle()
                    }
                }
            }
            .navigationTitle("Account")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

struct CoursesView: View {
    @State private var courses: [PublicCourse] = []
    @State private var error: String?

    var body: some View {
        List(courses) { course in
            VStack(alignment: .leading, spacing: 4) {
                Text(course.title).font(.headline)
                Text(course.teacherName).font(.subheadline).foregroundStyle(Palette.muted)
                Text(course.description).font(.caption).foregroundStyle(Palette.muted).lineLimit(3)
                Text("\(course.enrolledCount) enrolled · \(course.category)").font(.caption2)
            }
            .padding(.vertical, 4)
        }
        .navigationTitle("Courses")
        .overlay { if courses.isEmpty && error == nil { ProgressView() } }
        .safeAreaInset(edge: .bottom) { if let error { Text(error).foregroundStyle(.red).padding() } }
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
                    Text("\(dashboard.completedCourses) of \(dashboard.totalCourses) courses complete")
                    ProgressView(value: dashboard.overallProgress, total: 100)
                }
                ForEach(dashboard.enrolledCourses) { course in
                    NavigationLink {
                        CourseDetailView(courseId: course.courseId)
                    } label: {
                        VStack(alignment: .leading) {
                            Text(course.title).font(.headline)
                            Text("\(course.teacherName) · \(Int(course.progressPercentage))%")
                                .font(.caption)
                                .foregroundStyle(Palette.muted)
                        }
                    }
                }
            } else if let error {
                Text(error).foregroundStyle(.red)
            } else {
                ProgressView()
            }
        }
        .navigationTitle("My courses")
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
                    Text(course.teacherName).foregroundStyle(Palette.muted)
                }
                ForEach(course.modules) { module in
                    Section(module.title) {
                        ForEach(module.lessons) { lesson in
                            NavigationLink(lesson.title) {
                                LessonView(lessonId: lesson.lessonId)
                            }
                        }
                    }
                }
            } else if let error {
                Text(error)
            } else {
                ProgressView()
            }
        }
        .navigationTitle(course?.title ?? "Course")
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
                    Text(lesson.title).font(.title2.weight(.bold))
                    if let raw = lesson.videoUrl, let url = URL(string: raw) {
                        VideoPlayer(player: AVPlayer(url: url))
                            .frame(height: 220)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    if let body = lesson.body {
                        Text(stripHTML(body))
                    }
                    if let raw = lesson.documentUrl, let url = absolute(raw) {
                        Link("Open document", destination: url)
                    }
                } else if let error {
                    Text(error)
                } else {
                    ProgressView()
                }
            }
            .padding()
        }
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
                    Label("Sign in to learn Arabic", systemImage: "person")
                } description: {
                    Text("The course and your progress stay on your account.")
                } actions: {
                    Button("Sign in") { showAccount = true }.buttonStyle(.borderedProminent)
                }
            } else if let error {
                ContentUnavailableView("Arabic course unavailable", systemImage: "wifi.slash", description: Text(error))
            } else if books.isEmpty {
                ProgressView("Loading the course…")
            } else {
                List(books) { book in
                    NavigationLink("Book \(book.n)") {
                        List(book.units) { unit in
                            NavigationLink {
                                ArabicUnitView(unit: unit)
                            } label: {
                                VStack(alignment: .leading) {
                                    Text(unit.title.en).font(.headline)
                                    Text(unit.title.ar).foregroundStyle(Palette.muted)
                                }
                            }
                        }
                        .navigationTitle("Book \(book.n)")
                    }
                }
            }
        }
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
                VStack(alignment: .leading) {
                    Text("Lesson \(lesson.n)").font(.caption).foregroundStyle(Palette.goldDeep)
                    Text(lesson.title.en).font(.headline)
                    Text(lesson.title.ar)
                }
            }
        }
        .navigationTitle(unit.title.en)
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
                Text(lesson.intro.ar).frame(maxWidth: .infinity, alignment: .trailing)
            }
            Section("Dialogue") {
                ForEach(Array(lesson.dialogue.enumerated()), id: \.offset) { _, line in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(line.who).font(.caption).foregroundStyle(Palette.muted)
                        Text(line.ar).font(.title3).frame(maxWidth: .infinity, alignment: .trailing)
                        Text(line.tr).italic().foregroundStyle(Palette.muted)
                        Text(line.en)
                        if let au = line.au {
                            Button("Play") { play(au) }
                        }
                    }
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
                        Text(word.ar).font(.title3)
                        if let au = word.au {
                            Button { play(au) } label: { Image(systemName: "speaker.wave.2") }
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
        .navigationTitle(lesson.title.en)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func play(_ file: String) {
        let url = API.origin.appending(path: "learn-arabic/audio/\(file)")
        player = AVPlayer(url: url)
        player?.play()
    }
}
