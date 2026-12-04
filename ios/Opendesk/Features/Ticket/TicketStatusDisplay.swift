import Foundation

/// How a workspace shows its ticket statuses (contracts/api.md `WorkspaceSettings`): the
/// names it gives them, the ones it hides from the menus agents pick from, and the words
/// for finishing a ticket. Finishing always sets `solved`; it is named after solved's own
/// label, so a workspace that labels it Closed reads "Close" and "Send and close".
struct StatusDisplay {
    /// How finishing is named.
    enum Verb: Equatable {
        case solve, close
        /// A label of the workspace's own ("Done"): "Mark as Done".
        case mark(String)
    }

    var labels: [String: DisplayOverride]
    /// Sending and finishing on a segment of its own before Send.
    var finishButton: Bool

    init(_ settings: WorkspaceSettings?) {
        labels = settings?.statusLabels ?? [:]
        finishButton = settings?.sendAndFinishButton ?? false
    }

    /// What finishing sets, whatever it is called.
    let finish = TicketStatus.solved

    func title(_ status: TicketStatus) -> String {
        let label = labels[status.rawValue]?.label?.trimmingCharacters(in: .whitespaces) ?? ""
        return label.isEmpty ? status.title : label
    }

    /// Left out of the status menus; solved never is, since it is how a ticket finishes.
    func hidden(_ status: TicketStatus) -> Bool {
        status != .solved && status != .open && labels[status.rawValue]?.hidden == true
    }

    /// The statuses an agent may pick, in menu order, keeping the ticket's current one.
    func offered(current: TicketStatus? = nil) -> [TicketStatus] {
        TicketStatus.allCases.filter { $0 == current || !hidden($0) }
    }

    var verb: Verb {
        let name = labels[TicketStatus.solved.rawValue]?.label?.trimmingCharacters(in: .whitespaces) ?? ""
        switch name.lowercased() {
        case "", TicketStatus.solved.rawValue: return .solve
        case TicketStatus.closed.rawValue: return .close
        default: return .mark(name)
        }
    }

    /// The ticket header's button.
    var finishTitle: String {
        switch verb {
        case .solve: String(localized: "Solve")
        case .close: String(localized: "Close")
        case let .mark(status): String(localized: "Mark as \(status)")
        }
    }

    /// A menu item that finishes the ticket.
    var finishCommand: String {
        switch verb {
        case .solve: String(localized: "Solve ticket")
        case .close: String(localized: "Close ticket")
        case let .mark(status): String(localized: "Mark ticket as \(status)")
        }
    }

    func finishToast(_ number: Int) -> String {
        switch verb {
        case .solve: String(localized: "Solved #\(number)")
        case .close: String(localized: "Closed #\(number)")
        case let .mark(status): String(localized: "Marked #\(number) as \(status)")
        }
    }

    /// The composer's finish segment: "Send and solve", "Add note and close".
    func sendAndFinish(note: Bool) -> String {
        switch verb {
        case .solve:
            note ? String(localized: "Add note and solve") : String(localized: "Send and solve")
        case .close:
            note ? String(localized: "Add note and close") : String(localized: "Send and close")
        case let .mark(status):
            note ? String(localized: "Add note and mark as \(status)") : String(localized: "Send and mark as \(status)")
        }
    }

    /// The toast after setting a status by hand.
    func statusToast(_ status: TicketStatus, number: Int) -> String {
        switch status {
        case finish: finishToast(number)
        case .open: String(localized: "Reopened #\(number)")
        default: String(localized: "Marked #\(number) \(title(status).lowercased())")
        }
    }
}

extension AppEnvironment {
    /// The open workspace's status names, hidden statuses and finish words.
    var statusDisplay: StatusDisplay { StatusDisplay(session.workspace?.workspace.settings) }
}
