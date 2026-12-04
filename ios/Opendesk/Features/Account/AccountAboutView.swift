import SwiftUI

/// The app's version, the server it talks to, and where to read more.
struct AccountAboutView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var web: AccountWebPage?

    private var instance: Instance { env.session.instance }
    private var links: InstanceLinks { env.session.links }

    var body: some View {
        AccountPage(title: String(localized: "About")) {
            VStack(spacing: 12) {
                ODLogoMark()
                    .fill(Theme.fg)
                    .frame(width: 34, height: 34)
                    .frame(width: 68, height: 68)
                    .background(Theme.surface, in: RoundedRectangle(cornerRadius: 17, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 17, style: .continuous).strokeBorder(Theme.line, lineWidth: 1))
                    .accessibilityHidden(true)
                VStack(spacing: 3) {
                    Text("\(links.name) for \(AppInfo.device)").font(ODFont.sans(18, weight: .semibold)).foregroundStyle(Theme.fg)
                    Text("Version \(AppInfo.version) (\(AppInfo.build))").font(ODFont.mono(12.5)).foregroundStyle(Theme.fg3)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 12)

            AccountSection(title: String(localized: "Server")) {
                AccountRow(symbol: "server.rack", tone: .cyan, title: String(localized: "Address")) { value(instance.displayHost) }
                AccountDivider()
                AccountRow(symbol: instance.selfHosted ? "house" : "cloud", tone: instance.selfHosted ? .green : .blue, title: String(localized: "Kind")) {
                    value(instance.selfHosted ? "Self-hosted" : "Hosted")
                }
                AccountDivider()
                AccountRow(symbol: "bell.badge", tone: .rose, title: String(localized: "Push")) { value(pushValue) }
            }

            AccountSection(title: String(localized: "More")) {
                if let website = links.website {
                    link("Website", symbol: "globe", tone: .blue, url: website)
                }
                if let docs = links.documentation {
                    AccountDivider()
                    link("Documentation", symbol: "book", tone: .violet, url: docs)
                }
                if let source = links.sourceCode {
                    AccountDivider()
                    link("Source code", symbol: "chevron.left.forwardslash.chevron.right", tone: .gray, url: source)
                }
                if let privacy = links.policy(.privacy) {
                    AccountDivider()
                    link("Privacy", symbol: "hand.raised", tone: .green, url: privacy)
                }
                if let terms = links.policy(.terms) {
                    AccountDivider()
                    link("Terms", symbol: "doc.text", tone: .amber, url: terms)
                }
            }
        }
        .accountWebSheet($web)
    }

    private var pushValue: String {
        switch env.push.mode {
        case .off: "Not set up"
        case .relay: "Through the relay"
        case .direct: "Direct to Apple"
        }
    }

    private func value(_ text: String) -> some View {
        Text(text).font(ODFont.sans(14.5)).foregroundStyle(Theme.fg3).lineLimit(1)
    }

    private func link(_ title: String, symbol: String, tone: Tone, url: URL) -> some View {
        Button {
            Haptics.tap()
            web = AccountWebPage(url: url)
        } label: {
            AccountRow(symbol: symbol, tone: tone, title: title) {
                Image(systemName: "arrow.up.right").font(.system(size: 12, weight: .semibold)).foregroundStyle(Theme.fg4)
            }
        }
        .buttonStyle(RowPressStyle())
    }
}
