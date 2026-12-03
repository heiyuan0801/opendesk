import Foundation

/// One server: the build's default or an instance chosen at runtime
/// (contracts/native.md "Finding an instance").
struct Instance: Codable, Hashable, Sendable {
    /// Where the web app lives, including a self-host's shared origin.
    var appOrigin: URL
    var apiURL: URL
    var gatewayURL: URL?
    var selfHosted: Bool

    static let unconfigured: Instance = {
        let placeholder = URL(string: "https://unconfigured.opendesk.invalid")!
        return Instance(appOrigin: placeholder, apiURL: placeholder, gatewayURL: nil, selfHosted: true)
    }()

    #if DEBUG && targetEnvironment(simulator)
    /// `make api`, `make realtime` and `make web` on this Mac (the simulator shares its localhost).
    static let localDev = Instance(
        appOrigin: URL(string: "http://localhost:5173")!,
        apiURL: URL(string: "http://localhost:8080")!,
        gatewayURL: URL(string: "ws://localhost:4000/socket"),
        selfHosted: true
    )
    #endif

    static var bundledDefault: Instance? {
        guard let raw = AppInfo.setting("ODDefaultAppURL"), let origin = try? InstanceResolver.normalize(raw) else { return nil }
        var api = origin
        if let rawAPI = AppInfo.setting("ODDefaultAPIURL") {
            guard let candidate = InstanceResolver.webURL(rawAPI) else { return nil }
            api = InstanceResolver.trimmed(candidate)
        }
        var gateway: URL?
        if let rawGateway = AppInfo.setting("ODDefaultGatewayURL") {
            guard let candidate = InstanceResolver.gatewayURL(rawGateway, origin: origin) else { return nil }
            gateway = candidate
        }
        return Instance(appOrigin: origin, apiURL: api, gatewayURL: gateway,
            selfHosted: api == origin || InstanceResolver.isLocalOrPrivate(origin.host() ?? ""))
    }

    /// Production builds only connect to the service configured at build time.
    static let fixedHosted: Instance? = {
        #if DEBUG
        return nil
        #else
        guard AppInfo.setting("ODDefaultAPIURL") != nil, var instance = bundledDefault,
              instance.gatewayURL != nil else { return .unconfigured }
        instance.selfHosted = false
        return instance
        #endif
    }()

    var isConfigured: Bool { appOrigin != Self.unconfigured.appOrigin }

    var usesAllowedTransport: Bool {
        InstanceResolver.isAllowed(appOrigin) && InstanceResolver.isAllowed(apiURL)
            && (gatewayURL.map { InstanceResolver.isAllowed($0, socket: true) } ?? true)
    }

    /// System passkeys require a domain associated with this build.
    var passkeysSupported: Bool {
        guard let host = appOrigin.host()?.lowercased(), let associated = AppInfo.setting("ODAssociatedHost")?.lowercased(),
              !associated.hasSuffix(".invalid"), appOrigin.scheme == "https" else { return false }
        return host == associated
    }

    /// The address as people type it.
    var displayHost: String {
        var host = appOrigin.host() ?? appOrigin.absoluteString
        if let port = appOrigin.port { host += ":\(port)" }
        return host
    }

    /// The name the Keychain and preferences use for this server.
    var storageKey: String { apiURL.absoluteString.lowercased() }

    /// The gateway the web app would use: the configured one, or `/socket` on the app origin.
    var resolvedGatewayURL: URL {
        if let gatewayURL { return gatewayURL }
        var components = URLComponents(url: appOrigin, resolvingAgainstBaseURL: false) ?? URLComponents()
        components.scheme = appOrigin.scheme == "http" ? "ws" : "wss"
        components.path = "/socket"
        return components.url ?? appOrigin
    }

    /// Resolves signed-in routes at the app origin and the app home at its configured entry.
    func webURL(path: String) -> URL? {
        if path.isEmpty || path == "/", let raw = AppInfo.setting("ODDefaultAppURL"),
           (try? InstanceResolver.normalize(raw)) == appOrigin, let entry = InstanceResolver.webURL(raw) {
            return entry
        }
        return URL(string: path, relativeTo: appOrigin)?.absoluteURL
    }
}

enum InstanceError: LocalizedError, Equatable {
    case empty
    case invalid
    case insecure
    case notFound
    case unreachable(String)

    var errorDescription: String? {
        switch self {
        case .empty: "Enter your opendesk address."
        case .invalid: "That doesn't look like a web address."
        case .insecure: "Use an https address."
        case .notFound: "No opendesk server answered at that address."
        case let .unreachable(detail): "Couldn't reach that server. \(detail)"
        }
    }
}

/// Turns what someone typed into an instance, by reading the runtime config
/// the web app already uses, then checking the API answers.
struct InstanceResolver: Sendable {
    var session: URLSession = .shared

    /// `help.acme.com`, `https://desk.acme.com/inbox` → an origin.
    static func normalize(_ raw: String) throws -> URL {
        var text = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { throw InstanceError.empty }
        let lowered = text.lowercased()
        let hadScheme = lowered.hasPrefix("http://") || lowered.hasPrefix("https://")
        if !hadScheme {
            if lowered.contains("://") { throw InstanceError.invalid }
            text = "https://" + text
        }
        guard var components = URLComponents(string: text), let host = components.host?.lowercased(), !host.isEmpty,
              components.user == nil, components.password == nil,
              host.contains(".") || host == "localhost" || host == "::1" || host == "[::1]"
        else { throw InstanceError.invalid }

        components.scheme = components.scheme?.lowercased()
        components.host = host
        components.path = ""
        components.query = nil
        components.fragment = nil
        components.user = nil
        components.password = nil

        #if DEBUG
        if !hadScheme && isLocalOrPrivate(host) {
            // Typed without a scheme, a dev machine is plain http; an explicit https:// (the self-host Caddy) stays.
            components.scheme = "http"
        }
        #endif
        guard let url = components.url else { throw InstanceError.invalid }
        guard isAllowed(url) else { throw InstanceError.insecure }
        return url
    }

    /// localhost, `.local`, and private, loopback and link-local IPv4.
    static func isLocalOrPrivate(_ host: String) -> Bool {
        if host == "localhost" || host.hasSuffix(".localhost") || host.hasSuffix(".local") || host == "::1" || host == "[::1]" {
            return true
        }
        let octets = host.split(separator: ".", omittingEmptySubsequences: false)
        let parts = octets.compactMap { Int($0) }
        guard octets.count == 4, parts.count == 4, parts.allSatisfy({ (0 ... 255).contains($0) }) else { return false }
        switch (parts[0], parts[1]) {
        case (10, _), (127, _), (192, 168), (169, 254): return true
        case (172, let b) where (16 ... 31).contains(b): return true
        default: return false
        }
    }

    static func isAllowed(_ url: URL, socket: Bool = false) -> Bool {
        guard let scheme = url.scheme?.lowercased(), let host = url.host()?.lowercased(), !host.isEmpty,
              url.user() == nil, url.password() == nil else { return false }
        if scheme == (socket ? "wss" : "https") { return true }
        #if DEBUG
        return scheme == (socket ? "ws" : "http") && isLocalOrPrivate(host)
        #else
        return false
        #endif
    }

    /// A service or published link, preserving its path and query.
    static func webURL(_ raw: String, relativeTo origin: URL? = nil) -> URL? {
        guard let url = URL(string: raw, relativeTo: origin)?.absoluteURL, isAllowed(url) else { return nil }
        return url
    }

    #if DEBUG
    /// Reads `/config.json`, falling back to the single-domain self-host shape
    /// (API on the same origin, gateway at `/socket`). Returns the instance and its sign-in options.
    func resolve(_ raw: String) async throws -> (Instance, AuthConfig) {
        let origin = try Self.normalize(raw)
        // Any address is the demo server: nothing leaves the device.
        if DemoMode.isOn { return (DemoMode.instance, DemoMode.authConfig) }
        var candidate = Instance(appOrigin: origin, apiURL: origin, gatewayURL: nil, selfHosted: true)
        if let bundled = Instance.bundledDefault, bundled.appOrigin == origin {
            candidate = bundled
            if AppInfo.setting("ODDefaultAPIURL") != nil { return try await check(bundled) }
        }
        if let runtime = try? await runtimeConfig(at: origin) {
            if !runtime.apiUrl.isEmpty {
                guard let api = Self.webURL(runtime.apiUrl, relativeTo: origin) else { throw InstanceError.insecure }
                candidate.apiURL = Self.trimmed(api)
            }
            if candidate.gatewayURL == nil, let gateway = runtime.gatewayUrl, !gateway.isEmpty {
                guard let url = Self.gatewayURL(gateway, origin: origin) else { throw InstanceError.insecure }
                candidate.gatewayURL = url
            }
            candidate.selfHosted = runtime.selfHosted ?? true
        }
        return (candidate, try await authConfig(for: candidate.apiURL))
    }

    func runtimeConfig(at origin: URL) async throws -> RuntimeConfig {
        if DemoMode.isOn { return RuntimeConfig(apiUrl: DemoMode.instance.apiURL.absoluteString, gatewayUrl: nil, selfHosted: false, turnstileSiteKey: nil) }
        var request = URLRequest(url: origin.appending(path: "config.json"))
        request.timeoutInterval = 10
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse, http.statusCode == 200 else { throw InstanceError.notFound }
        return try JSONDecoder().decode(RuntimeConfig.self, from: data)
    }
    #endif

    func check(_ instance: Instance) async throws -> (Instance, AuthConfig) {
        guard instance.isConfigured else { throw InstanceError.empty }
        #if DEBUG
        if instance == Instance.bundledDefault, AppInfo.setting("ODDefaultAPIURL") == nil {
            return try await resolve(instance.appOrigin.absoluteString)
        }
        #endif
        return (instance, try await authConfig(for: instance.apiURL))
    }

    func authConfig(for apiURL: URL) async throws -> AuthConfig {
        guard Self.isAllowed(apiURL) else { throw InstanceError.insecure }
        if let fixed = Instance.fixedHosted, !fixed.isConfigured || apiURL != fixed.apiURL { throw InstanceError.insecure }
        #if DEBUG
        if DemoMode.isOn { return DemoMode.authConfig }
        #endif
        var request = URLRequest(url: apiURL.appending(path: "v1/auth/config"))
        request.timeoutInterval = 12
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue(AppInfo.clientHeader, forHTTPHeaderField: "OD-Client")
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch let error as URLError {
            throw InstanceError.unreachable(error.localizedDescription)
        }
        guard let http = response as? HTTPURLResponse, http.statusCode == 200,
              let config = try? APICoding.decoder.decode(AuthConfig.self, from: data)
        else { throw InstanceError.notFound }
        return config
    }

    /// A WebSocket endpoint or a path on the app origin.
    static func gatewayURL(_ raw: String, origin: URL) -> URL? {
        guard let resolved = URL(string: raw, relativeTo: origin)?.absoluteURL,
              var components = URLComponents(url: resolved, resolvingAgainstBaseURL: false) else { return nil }
        switch components.scheme?.lowercased() {
        case "http": components.scheme = "ws"
        case "https": components.scheme = "wss"
        case "ws", "wss": break
        default: return nil
        }
        guard let socket = components.url, isAllowed(socket, socket: true) else { return nil }
        return socket
    }

    /// Drops a trailing slash so `appending(path:)` builds clean URLs.
    static func trimmed(_ url: URL) -> URL {
        var text = url.absoluteString
        while text.hasSuffix("/") { text.removeLast() }
        return URL(string: text) ?? url
    }
}
