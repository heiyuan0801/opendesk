import Foundation

/// Public links for the open server, with build settings as the initial values.
struct InstanceLinks: Sendable {
    enum Policy: String {
        case privacy, terms, contact
    }

    private struct Settings: Decodable, Sendable {
        var name: String?
        var websiteUrl: String?
        var docsUrl: String?
        var termsUrl: String?
        var privacyUrl: String?
    }

    private struct Policies: Decodable, Sendable {
        struct Document: Decodable, Sendable {
            let kind: String
            let url: String
        }
        let documents: [Document]
    }

    let name: String
    let website: URL?
    let documentation: URL?
    let sourceCode: URL?
    let supportEmail: String?
    private let policyURLs: [String: URL]

    init(instance: Instance) {
        self.init(instance: instance, settings: nil, policies: nil)
    }

    private init(instance: Instance, settings: Settings?, policies: Policies?) {
        let bundledWebsite = AppInfo.setting("ODWebsiteURL").flatMap { InstanceResolver.webURL($0) }
        let bundledDocs = AppInfo.setting("ODDocumentationURL").flatMap { InstanceResolver.webURL($0) }
        let preferredName = settings?.name?.trimmingCharacters(in: .whitespacesAndNewlines)
        let fixed = Instance.fixedHosted != nil
        name = fixed ? AppInfo.displayName : preferredName.flatMap { $0.isEmpty ? nil : $0 } ?? AppInfo.displayName

        let websiteBase = fixed ? bundledWebsite : Self.publishedURL(settings?.websiteUrl, instance: instance) ?? bundledWebsite
        website = websiteBase ?? (instance.isConfigured ? instance.appOrigin : nil)
        documentation = fixed ? bundledDocs : Self.publishedURL(settings?.docsUrl, instance: instance) ?? bundledDocs
        sourceCode = AppInfo.setting("ODSourceURL").flatMap { InstanceResolver.webURL($0) }
        supportEmail = AppInfo.setting("ODSupportEmail").flatMap { address in
            let parts = address.split(separator: "@", omittingEmptySubsequences: false)
            return parts.count == 2 && parts.allSatisfy { !$0.isEmpty } &&
                address.rangeOfCharacter(from: .whitespacesAndNewlines.union(CharacterSet(charactersIn: "?#"))) == nil ? address : nil
        }

        var links: [String: URL] = [:]
        for document in policies?.documents ?? [] {
            links[document.kind] = Self.publishedURL(document.url, instance: instance)
        }
        links[Policy.privacy.rawValue] = links[Policy.privacy.rawValue]
            ?? Self.publishedURL(settings?.privacyUrl, instance: instance) ?? websiteBase?.appending(path: "privacy")
        links[Policy.terms.rawValue] = links[Policy.terms.rawValue]
            ?? Self.publishedURL(settings?.termsUrl, instance: instance) ?? websiteBase?.appending(path: "terms")
        links[Policy.contact.rawValue] = links[Policy.contact.rawValue] ?? websiteBase?.appending(path: "contact")
        policyURLs = links
    }

    static func load(from client: APIClient) async -> InstanceLinks {
        let language = Locale.preferredLanguages.first ?? "en"
        async let settings: Settings? = try? client.get("v1/public/site-settings", workspace: .none, authorized: false)
        async let policies: Policies? = try? client.get("v1/public/site-policies", query: [URLQueryItem(name: "lang", value: language)],
            workspace: .none, authorized: false)
        return await InstanceLinks(instance: client.instance, settings: settings, policies: policies)
    }

    func docs(_ path: String) -> URL? { documentation?.appending(path: path) }

    func policy(_ kind: Policy) -> URL? { policyURLs[kind.rawValue] }

    private static func publishedURL(_ value: String?, instance: Instance) -> URL? {
        guard let value, !value.isEmpty, let url = InstanceResolver.webURL(value, relativeTo: instance.appOrigin),
              let host = url.host()?.lowercased() else { return nil }
        if let fixed = Instance.fixedHosted {
            guard url.scheme == "https", host == fixed.appOrigin.host(), url.port == fixed.appOrigin.port else { return nil }
            return url
        }
        // Older servers may publish the upstream's default links. Keep an unrelated
        // instance's links on its own brand.
        if isUpstream(host), !isUpstream(instance.appOrigin.host()?.lowercased() ?? "") { return nil }
        return url
    }

    private static func isUpstream(_ host: String) -> Bool {
        host == "opendesk.sh" || host.hasSuffix(".opendesk.sh")
    }
}
