import Foundation

/// An RFC 9457 problem from the API, or a transport failure.
struct APIError: LocalizedError, Sendable, Equatable {
    var status: Int
    var code: String?
    var title: String?
    var detail: String?
    var fieldErrors: [FieldError]

    struct FieldError: Decodable, Sendable, Equatable {
        var message: String?
        var location: String?
    }

    /// No answer at all (offline, DNS, TLS, timeout).
    static func transport(_ error: URLError) -> APIError {
        let message: String
        switch error.code {
        case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed:
            message = String(localized: "You're offline. Check your connection and try again.")
        case .timedOut:
            message = String(localized: "The server took too long to answer.")
        case .cannotFindHost, .cannotConnectToHost, .dnsLookupFailed:
            message = String(localized: "Couldn't reach the server.")
        case .secureConnectionFailed, .serverCertificateUntrusted, .serverCertificateHasBadDate, .serverCertificateNotYetValid:
            message = String(localized: "The server's certificate isn't trusted.")
        default:
            message = String(localized: "Something went wrong with the connection.")
        }
        return APIError(status: 0, code: "transport", title: nil, detail: message, fieldErrors: [])
    }

    static let decoding = APIError(status: 0, code: "decoding", title: nil, detail: String(localized: "The server sent an answer this app doesn't understand. Update the app or try again."), fieldErrors: [])
    static let signedOut = APIError(status: 401, code: "unauthenticated", title: nil, detail: String(localized: "Your session ended. Sign in again."), fieldErrors: [])

    static func parse(status: Int, data: Data) -> APIError {
        struct Problem: Decodable {
            var title: String?
            var detail: String?
            var code: String?
            var errors: [FieldError]?
        }
        let problem = try? JSONDecoder().decode(Problem.self, from: data)
        return APIError(status: status, code: problem?.code, title: problem?.title, detail: problem?.detail, fieldErrors: problem?.errors ?? [])
    }

    var isTransport: Bool { status == 0 && code == "transport" }
    var isUnauthenticated: Bool { status == 401 && (code == nil || code == "unauthenticated") }

    /// Use localized messages for known codes and fall back to a localized HTTP status
    /// when the service returns a detail in a different language.
    var errorDescription: String? {
        let appLanguage = Bundle.main.preferredLocalizations.first
        let canShowDetail = status == 0 || appLanguage == nil || appLanguage == "en"
        switch code {
        case "invalid_credentials": return String(localized: "That email and password don't match.")
        case "invalid_code": return String(localized: "That code didn't work. Try a fresh one.")
        case "mfa_required": return String(localized: "Sign in again with your two-factor code to do this.")
        case "reauth_required": return String(localized: "This needs a sign-in from the last 12 hours. Sign in again to confirm it's you.")
        case "captcha_failed": return String(localized: "This device couldn't be verified. Try again, or sign in another way.")
        case "rate_limited": return String(localized: "Too many tries. Wait a moment and try again.")
        case "email_taken": return String(localized: "An account with that email already exists.")
        case "signup_disabled": return String(localized: "This server only accepts invited people.")
        case "weak_password": return (canShowDetail ? detail : nil) ?? String(localized: "Choose a different password.")
        case "password_breached": return (canShowDetail ? detail : nil) ?? String(localized: "This password appeared in a data breach. Choose a different one.")
        case "workspace_required": return String(localized: "Pick a workspace first.")
        case "forbidden": return String(localized: "You don't have access to that.")
        case "not_found": return String(localized: "That isn't here any more.")
        case "sole_owner": return String(localized: "Transfer or delete the workspaces you own with other members first.")
        case "ai_balance_empty": return String(localized: "The AI balance is used up. An owner can add a top-up on the web.")
        case "ai_off", "ai_disabled", "assistant_off": return String(localized: "Ollie is turned off for this workspace.")
        case "assistant_busy": return String(localized: "Ollie is still working on the last message.")
        case "suggestion_not_pending": return String(localized: "That suggestion was already handled.")
        case "approval_not_pending": return String(localized: "That action was already decided or expired.")
        case "field_required": return (canShowDetail ? detail : nil) ?? String(localized: "Fill in the required fields before solving.")
        case "translation_provider_unavailable", "translation_channel_unavailable": return String(localized: "The translation service is unavailable. Try again or switch providers.")
        case "translation_language_unknown": return String(localized: "Couldn't detect the customer's language. Choose a language to translate the reply.")
        default: break
        }
        if canShowDetail {
            if let detail, !detail.isEmpty { return detail }
            if let first = fieldErrors.first?.message, !first.isEmpty { return first }
        }
        switch status {
        case 400, 422: return String(localized: "Check the information you entered and try again.")
        case 401: return String(localized: "Your session ended. Sign in again.")
        case 403: return String(localized: "You don't have access to that.")
        case 404: return String(localized: "That isn't here any more.")
        case 409: return String(localized: "Someone changed this at the same time. Refresh and try again.")
        case 413: return String(localized: "This file is too large.")
        case 429: return String(localized: "Too many requests. Wait a moment.")
        case 500...: return String(localized: "The server had a problem. Try again in a moment.")
        default: return (canShowDetail ? title : nil) ?? String(localized: "Something went wrong.")
        }
    }
}

extension Error {
    /// A person-facing line for any error.
    var userMessage: String {
        if let api = self as? APIError { return api.errorDescription ?? String(localized: "Something went wrong.") }
        if let url = self as? URLError { return APIError.transport(url).errorDescription ?? "" }
        if let localized = self as? LocalizedError, let text = localized.errorDescription { return text }
        return String(localized: "Something went wrong.")
    }

    var isCancellation: Bool {
        if self is CancellationError { return true }
        if let url = self as? URLError, url.code == .cancelled { return true }
        return false
    }
}
