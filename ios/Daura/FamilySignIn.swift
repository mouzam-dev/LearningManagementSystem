import AuthenticationServices
import CryptoKit
import Security
import SwiftUI

// How a parent signs in: with Apple, with Google, or with a code sent to their email. Children never sign in;
// their device is connected with a code from the parent's (FamilyViews.swift).

enum FamilyNonce {
    /// Random text that ties one sign-in to one answer.
    static func make() -> String {
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        return Data(bytes).base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }

    static func sha256(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
    }

    /// The hash as Google wants it for PKCE.
    static func challenge(_ text: String) -> String {
        Data(SHA256.hash(data: Data(text.utf8))).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
    }
}

/// Signing in with Google, in the system's own sign-in sheet. Needs the app's Google client id in Info.plist
/// (`GoogleClientID`); without one the button is not shown.
@MainActor
final class GoogleSignIn: NSObject, ASWebAuthenticationPresentationContextProviding {
    static let clientID: String? = (Bundle.main.object(forInfoDictionaryKey: "GoogleClientID") as? String).flatMap { $0.hasSuffix(".apps.googleusercontent.com") ? $0 : nil }

    private struct Tokens: Decodable { var id_token: String }

    private var session: ASWebAuthenticationSession?

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap(\.windows).first { $0.isKeyWindow } ?? ASPresentationAnchor()
    }

    /// Returns Google's token for the person, or nil if they closed the sheet.
    func token() async throws -> String? {
        guard let clientID = Self.clientID else { throw FamilyError.notSetUp }
        // Google's own scheme for an iOS client: its id, turned around.
        let scheme = clientID.split(separator: ".").reversed().joined(separator: ".")
        let redirect = "\(scheme):/oauth2redirect"
        let verifier = FamilyNonce.make() + FamilyNonce.make()

        var parts = URLComponents(string: "https://accounts.google.com/o/oauth2/v2/auth")!
        parts.queryItems = [
            URLQueryItem(name: "client_id", value: clientID), URLQueryItem(name: "redirect_uri", value: redirect),
            URLQueryItem(name: "response_type", value: "code"), URLQueryItem(name: "scope", value: "openid email profile"),
            URLQueryItem(name: "code_challenge", value: FamilyNonce.challenge(verifier)), URLQueryItem(name: "code_challenge_method", value: "S256"),
        ]

        let callback: URL? = try await withCheckedThrowingContinuation { continuation in
            let session = ASWebAuthenticationSession(url: parts.url!, callbackURLScheme: scheme) { url, error in
                if let error = error as? ASWebAuthenticationSessionError, error.code == .canceledLogin {
                    continuation.resume(returning: nil)
                } else if let url {
                    continuation.resume(returning: url)
                } else {
                    continuation.resume(throwing: FamilyError.offline)
                }
            }
            session.presentationContextProvider = self
            session.prefersEphemeralWebBrowserSession = false
            self.session = session
            session.start()
        }
        session = nil
        guard let callback else { return nil }
        guard let code = URLComponents(url: callback, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "code" })?.value else {
            throw FamilyError.server(status: 401, code: "invalid_token", message: "Google did not sign you in. Try again.")
        }

        var request = URLRequest(url: URL(string: "https://oauth2.googleapis.com/token")!)
        request.httpMethod = "POST"
        request.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
        var form = URLComponents()
        form.queryItems = [
            URLQueryItem(name: "client_id", value: clientID), URLQueryItem(name: "code", value: code), URLQueryItem(name: "code_verifier", value: verifier),
            URLQueryItem(name: "grant_type", value: "authorization_code"), URLQueryItem(name: "redirect_uri", value: redirect),
        ]
        request.httpBody = Data((form.percentEncodedQuery ?? "").utf8)
        guard let (data, _) = try? await URLSession.shared.data(for: request) else { throw FamilyError.offline }
        guard let tokens = try? JSONDecoder().decode(Tokens.self, from: data) else {
            throw FamilyError.server(status: 401, code: "invalid_token", message: "Google did not sign you in. Try again.")
        }
        return tokens.id_token
    }
}

/// The ways for a parent to sign in.
struct FamilySignInView: View {
    @State private var session = FamilySession.shared
    @State private var nonce = FamilyNonce.make()
    @State private var google = GoogleSignIn()
    @State private var working = false
    @State private var problem: String?
    @State private var email = ""
    @State private var code = ""
    @State private var codeSent = false
    @Environment(\.colorScheme) private var colorScheme
    @FocusState private var codeFocused: Bool

    var body: some View {
        Section {
            // The two buttons are one row without a card behind it, the same size and shape.
            VStack(spacing: 12) {
                if session.options.apple {
                    SignInWithAppleButton(.signIn) { request in
                        request.requestedScopes = [.fullName, .email]
                        request.nonce = FamilyNonce.sha256(nonce)
                    } onCompletion: { result in
                        apple(result)
                    }
                    .signInWithAppleButtonStyle(colorScheme == .dark ? .white : .black)
                    .id(colorScheme) // the button keeps its first style otherwise
                    .frame(maxWidth: 375) // Apple's button grows no wider
                    .frame(height: 50)
                    .clipShape(Capsule())
                }
                if session.options.google, GoogleSignIn.clientID != nil {
                    Button {
                        run {
                            guard let token = try await google.token() else { return }
                            try await session.signIn(google: token)
                        }
                    } label: {
                        Label("Sign in with Google", systemImage: "g.circle.fill")
                            .font(.system(size: 19, weight: .medium)) // as Apple's button at this height
                            .foregroundStyle(Color.primary)
                            .frame(maxWidth: 375).frame(height: 50)
                            .background(Color(.secondarySystemGroupedBackground), in: Capsule())
                            .overlay(Capsule().strokeBorder(Color(.separator)))
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(maxWidth: .infinity)
            .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
            .listRowBackground(Color.clear)
        } header: {
            Text("For a parent")
        } footer: {
            Text("Children do not sign in. Sign in here, add your children, then connect each child's device with a code.")
        }
        .disabled(working)

        if session.options.email {
            Section {
                TextField("Email", text: $email)
                    .textContentType(.emailAddress).keyboardType(.emailAddress).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .disabled(codeSent)
                if codeSent {
                    TextField("6-digit code", text: $code)
                        .textContentType(.oneTimeCode).keyboardType(.numberPad).focused($codeFocused)
                    Button("Sign In") {
                        run { try await session.signIn(email: email.trimmingCharacters(in: .whitespaces), code: code.trimmingCharacters(in: .whitespaces)) }
                    }
                    .disabled(code.trimmingCharacters(in: .whitespaces).count != 6)
                    Button("Use another email") {
                        codeSent = false
                        code = ""
                    }
                } else {
                    Button("Email Me a Code") {
                        run {
                            try await session.sendCode(to: email.trimmingCharacters(in: .whitespaces))
                            codeSent = true
                            codeFocused = true
                        }
                    }
                    .disabled(!email.contains("@"))
                }
            } header: {
                Text("Or with your email")
            } footer: {
                if codeSent { Text("We sent a code to \(email). It works for 10 minutes.") }
            }
            .disabled(working)
        }

        if let problem {
            Section { Text(problem).foregroundStyle(.red) }
        }
    }

    private func apple(_ result: Result<ASAuthorization, Error>) {
        guard case .success(let authorization) = result, let credential = authorization.credential as? ASAuthorizationAppleIDCredential,
              let token = credential.identityToken.flatMap({ String(data: $0, encoding: .utf8) }) else {
            if case .failure(let error) = result, (error as? ASAuthorizationError)?.code != .canceled { problem = "Apple did not sign you in. Try again." }
            return
        }
        // Apple gives the name only the first time.
        let name = credential.fullName.map { PersonNameComponentsFormatter().string(from: $0) }.flatMap { $0.isEmpty ? nil : $0 }
        let used = nonce
        nonce = FamilyNonce.make()
        run { try await session.signIn(apple: token, nonce: used, name: name) }
    }

    private func run(_ work: @escaping () async throws -> Void) {
        working = true
        problem = nil
        Task {
            do {
                try await work()
            } catch {
                problem = error.localizedDescription
            }
            working = false
        }
    }
}
