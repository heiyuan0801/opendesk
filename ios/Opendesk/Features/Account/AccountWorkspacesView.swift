import SwiftUI

/// The workspaces you belong to: switch between them, or start a new one.
struct AccountWorkspacesView: View {
    @Environment(AppEnvironment.self) private var env
    @State private var creating = false

    var body: some View {
        AccountPage(title: String(localized: "Workspaces")) {
            VStack(alignment: .leading, spacing: 8) {
                SectionLabel(env.session.memberships.count == 1 ? String(localized: "Your workspace") : String(localized: "Your \(env.session.memberships.count) workspaces"))
                    .padding(.horizontal, 4)
                WorkspaceList()
                Text("Switching keeps you signed in. Notifications and the inbox follow the workspace you open.")
                    .font(ODFont.footnote)
                    .foregroundStyle(Theme.fg3)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 4)
                    .padding(.top, 2)
            }
            AccountSection {
                Button {
                    Haptics.tap()
                    creating = true
                } label: {
                    AccountRow(symbol: "plus", tone: .orange, title: String(localized: "Create a workspace"), subtitle: String(localized: "A separate helpdesk with its own mailboxes and people"))
                }
                .buttonStyle(RowPressStyle())
            }
        }
        .sheet(isPresented: $creating) {
            AccountCreateWorkspaceSheet()
                .presentationDetents([.height(330)])
                .presentationCornerRadius(Theme.Radius.sheet)
        }
        #if DEBUG
        .onAppear(perform: handleDemo)
        .onChange(of: env.router.demoAction) { _, _ in handleDemo() }
        #endif
    }

    private func handleDemo() {
        if AccountDemo.take("new-workspace", from: env.router) { creating = true }
    }
}

private struct AccountCreateWorkspaceSheet: View {
    @Environment(AppEnvironment.self) private var env
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            AccountSheetHeader(title: String(localized: "New workspace"), subtitle: String(localized: "You'll be its owner. You can invite people from the web app.")) { dismiss() }
            CreateWorkspaceForm()
            Spacer(minLength: 0)
        }
        .padding(22)
        .background(Theme.surface)
        .onChange(of: env.session.workspace?.id) { _, _ in
            env.toasts.show(String(localized: "Workspace created"), kind: .success)
            dismiss()
        }
    }
}
