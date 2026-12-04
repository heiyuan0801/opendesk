package com.heykefu.app;

import android.content.Context;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Native interface strings and labels for fixed service values. */
final class AndroidStrings {
    private static final Pattern REQUEST_ID = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Pattern MAX_FILE_MB = Pattern.compile("Files can be at most (\\d{1,4}) MB\\.");
    private static Context application;

    private AndroidStrings() {}

    static void initialize(Context context) {
        application = context.getApplicationContext();
    }

    static String string(int resource) {
        return application.getString(resource);
    }

    static String string(int resource, Object... arguments) {
        return application.getString(resource, arguments);
    }

    static String quantity(int resource, int count, Object... arguments) {
        return application.getResources().getQuantityString(resource, count, arguments);
    }

    static boolean isEnglish() {
        return string(R.string.interface_language_tag).equals("en");
    }

    static String label(String value) {
        if (value == null || value.isEmpty()) return "";
        if (!isEnglish()) {
            int resource = labelResource(value.toLowerCase(Locale.ROOT).replace('.', '_').replace(' ', '_'));
            if (resource != 0) return string(resource);
        }
        String spaced = value.replace('_', ' ');
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    private static int labelResource(String value) {
        return switch (value) {
            // Roles, presence, tickets and article content.
            case "owner" -> R.string.label_owner;
            case "admin" -> R.string.label_admin;
            case "agent" -> R.string.label_agent;
            case "member" -> R.string.label_member;
            case "lead" -> R.string.label_lead;
            case "viewer" -> R.string.label_viewer;
            case "online" -> R.string.label_online;
            case "away" -> R.string.label_away;
            case "offline" -> R.string.label_offline;
            case "open" -> R.string.label_open;
            case "pending" -> R.string.label_pending;
            case "on_hold" -> R.string.label_on_hold;
            case "solved" -> R.string.label_solved;
            case "closed" -> R.string.label_closed;
            case "spam" -> R.string.label_spam;
            case "urgent" -> R.string.label_urgent;
            case "high" -> R.string.label_high;
            case "normal" -> R.string.label_normal;
            case "low" -> R.string.label_low;
            case "draft" -> R.string.label_draft;
            case "published" -> R.string.label_published;
            case "unpublished" -> R.string.label_unpublished;
            case "archived" -> R.string.label_archived;
            case "scheduled" -> R.string.label_scheduled;
            case "private" -> R.string.label_private;
            case "public" -> R.string.label_public;
            case "workspace" -> R.string.label_workspace;
            case "team" -> R.string.label_team;

            // Mail folders, account states and ticket channels.
            case "inbox" -> R.string.label_inbox;
            case "unread" -> R.string.label_unread;
            case "read" -> R.string.label_read;
            case "starred" -> R.string.label_starred;
            case "sent" -> R.string.label_sent;
            case "archive" -> R.string.label_archive;
            case "drafts" -> R.string.label_drafts;
            case "snoozed" -> R.string.label_snoozed;
            case "trash", "deleted" -> R.string.label_trash;
            case "outbox" -> R.string.label_outbox;
            case "email", "mail" -> R.string.label_email;
            case "chat" -> R.string.label_chat;
            case "phone", "call" -> R.string.label_phone;
            case "api" -> R.string.label_api;
            case "portal" -> R.string.label_portal;
            case "widget" -> R.string.label_widget;
            case "whatsapp" -> R.string.label_whatsapp;
            case "sms" -> R.string.label_sms;
            case "active", "connected" -> R.string.label_active;
            case "healthy" -> R.string.label_healthy;
            case "disconnected" -> R.string.label_disconnected;
            case "reconnecting" -> R.string.label_reconnecting;
            case "reconnect_needed" -> R.string.label_reconnect_needed;
            case "paused" -> R.string.label_paused;
            case "syncing" -> R.string.label_syncing;
            case "error" -> R.string.label_error;
            case "disabled" -> R.string.label_disabled;
            case "pending_auth" -> R.string.label_pending_auth;

            // Notifications and background action states.
            case "assigned" -> R.string.label_assigned;
            case "new_ticket" -> R.string.label_new_ticket;
            case "mentioned" -> R.string.label_mentioned;
            case "customer_replied" -> R.string.label_customer_replied;
            case "sla_breached" -> R.string.label_sla_breached;
            case "scheduled_reply_failed" -> R.string.label_scheduled_reply_failed;
            case "ai_handoff" -> R.string.label_ai_handoff;
            case "ai_cap_reached" -> R.string.label_ai_cap_reached;
            case "ai_balance_low" -> R.string.label_ai_balance_low;
            case "ai_balance_out" -> R.string.label_ai_balance_out;
            case "auto_recharge_failed" -> R.string.label_auto_recharge_failed;
            case "ai_key_failed" -> R.string.label_ai_key_failed;
            case "thread_replied" -> R.string.label_thread_replied;
            case "collab_assigned" -> R.string.label_collab_assigned;
            case "collab_mention" -> R.string.label_collab_mention;
            case "wiki_mention" -> R.string.label_wiki_mention;
            case "wiki_comment" -> R.string.label_wiki_comment;
            case "wiki_reminder" -> R.string.label_wiki_reminder;
            case "team_joined" -> R.string.label_team_joined;
            case "import_finished" -> R.string.label_import_finished;
            case "support_channel_unhealthy" -> R.string.label_support_channel_unhealthy;
            case "queued" -> R.string.label_queued;
            case "running", "in_progress" -> R.string.label_running;
            case "ready" -> R.string.label_ready;
            case "success", "succeeded", "completed", "done" -> R.string.label_success;
            case "failed" -> R.string.label_failed;
            case "blocked" -> R.string.label_blocked;
            case "canceled", "cancelled" -> R.string.label_canceled;
            case "skipped" -> R.string.label_skipped;
            case "waiting", "awaiting_approval", "needs_approval", "pending_approval" -> R.string.label_waiting;
            case "approved" -> R.string.label_approved;
            case "declined", "rejected" -> R.string.label_declined;
            case "expired" -> R.string.label_expired;
            default -> 0;
        };
    }

    static String problem(int status, String code, JSONObject problem) {
        String detail = problem.optString("detail", "").trim();
        if (isEnglish() && !detail.isEmpty()) return detail;
        String localized = switch (code) {
            // Sign-in, access and security.
            case "invalid_credentials" -> switch (detail) {
                case "Your current password is incorrect." -> string(R.string.error_current_password);
                case "Your password is incorrect." -> string(R.string.error_password_incorrect);
                case "That passkey could not be verified. Try again." -> string(R.string.error_invalid_passkey);
                default -> string(R.string.error_invalid_credentials);
            };
            case "invalid_code" -> switch (detail) {
                case "That code is not valid. Try the current code from your app." -> string(R.string.error_current_code);
                case "That code does not match the last challenge sent to this address. Send a new one and try again." -> string(R.string.error_request_new_code);
                default -> string(R.string.error_invalid_code);
            };
            case "weak_password" -> switch (detail) {
                case "password must be at least 12 characters" -> string(R.string.error_password_min);
                case "password must be 128 characters or less" -> string(R.string.error_password_max);
                case "this password has appeared in a data breach; choose a different one" -> string(R.string.error_password_breached);
                case "Choose a password different from your current one." -> string(R.string.error_password_same);
                default -> string(R.string.error_weak_password);
            };
            case "invalid_name" -> string(R.string.error_invalid_name);
            case "invalid_email" -> string(R.string.error_invalid_email);
            case "email_taken" -> string(R.string.error_email_taken);
            case "email_unverified" -> string(R.string.error_email_unverified);
            case "verification_too_soon" -> string(R.string.error_verification_too_soon);
            case "captcha_failed", "invalid_attestation" -> string(R.string.error_captcha_failed);
            case "signup_disabled" -> string(R.string.error_signup_disabled);
            case "totp_not_started" -> string(R.string.error_totp_not_started);
            case "mfa_required" -> string(R.string.error_mfa_required);
            case "reauth_required" -> string(R.string.error_reauth_required);
            case "invalid_mfa_token" -> string(R.string.error_invalid_mfa_token);
            case "refresh_in_progress" -> string(R.string.error_refresh_in_progress);
            case "invalid_token", "invalid_link", "request_expired" -> string(R.string.error_request_expired);
            case "invalid_invitation" -> string(R.string.error_invalid_invitation);
            case "invitation_email_mismatch" -> string(R.string.error_invitation_email_mismatch);
            case "account_suspended" -> string(R.string.error_account_suspended);
            case "workspace_suspended" -> string(R.string.error_workspace_suspended);
            case "workspace_required" -> string(R.string.error_workspace_required);
            case "too_many_accounts" -> string(R.string.error_too_many_accounts);
            case "already_member" -> string(R.string.error_already_member);
            case "owner_cannot_leave", "sole_owner" -> string(R.string.error_owner_cannot_leave);
            case "invalid_passkey" -> string(R.string.error_invalid_passkey);
            case "passkey_exists" -> string(R.string.error_passkey_exists);
            case "passkey_limit" -> string(R.string.error_passkey_limit);
            case "passkeys_unavailable" -> string(R.string.error_passkeys_unavailable);
            case "push_unavailable", "push_failed" -> string(R.string.error_push_unavailable);

            // Workspaces, tickets, pages and attachments.
            case "feature_disabled" -> string(R.string.error_feature_disabled);
            case "plan_limit", "limit_reached", "knowledge_limit" -> string(R.string.error_plan_limit);
            case "collab_required" -> string(R.string.error_collab_required);
            case "not_on_team" -> string(R.string.error_not_on_team);
            case "ticket_merged" -> string(R.string.error_ticket_merged);
            case "ticket_alias_taken" -> string(R.string.error_ticket_alias_taken);
            case "reply_address_forbidden" -> string(R.string.error_reply_address_forbidden);
            case "reply_scheduled" -> string(R.string.error_reply_scheduled);
            case "chat_unreachable" -> string(R.string.error_chat_unreachable);
            case "contact_blocked", "blocked" -> string(R.string.error_contact_blocked);
            case "conversation_closed" -> string(R.string.error_conversation_closed);
            case "email_required", "no_email" -> string(R.string.error_email_required);
            case "page_changed" -> string(R.string.error_page_changed);
            case "page_cycle" -> string(R.string.error_page_cycle);
            case "page_in_trash", "trashed_with_parent" -> string(R.string.error_page_in_trash);
            case "not_in_trash" -> string(R.string.error_not_in_trash);
            case "page_too_deep" -> string(R.string.error_page_too_deep);
            case "page_too_large" -> string(R.string.error_page_too_large);
            case "wiki_full" -> string(R.string.error_wiki_full);
            case "attachments_off" -> string(R.string.error_attachments_off);
            case "attachments_too_large" -> string(R.string.error_attachments_too_large);
            case "too_many_files" -> string(R.string.error_too_many_files);
            case "file_type_refused", "file_type_not_allowed" -> string(R.string.error_file_type_refused);
            case "too_large" -> fileTooLarge(detail);
            case "name_taken" -> string(R.string.error_name_taken);
            case "default_brand" -> string(R.string.error_default_brand);

            // Mail providers and AI features.
            case "account_conflict", "identity_conflict" -> string(R.string.error_account_conflict);
            case "connection_failed" -> string(R.string.error_connection_failed);
            case "draft_busy" -> string(R.string.error_draft_busy);
            case "drafts_unsupported" -> string(R.string.error_drafts_unsupported);
            case "folder_missing" -> string(R.string.error_folder_missing);
            case "imap_off", "imap_unavailable" -> string(R.string.error_imap_off);
            case "reconnect_needed" -> string(R.string.error_reconnect_needed);
            case "send_failed", "mailbox_cannot_send", "system_send_off" -> string(R.string.error_send_failed);
            case "provider_error", "integration_failed", "support_channel_failed" -> string(R.string.error_provider_error);
            case "ai_disabled" -> string(R.string.error_ai_disabled);
            case "ai_off" -> string(R.string.error_ai_off);
            case "ai_busy", "ai_unavailable" -> string(R.string.error_ai_busy);
            case "ai_bad_output" -> string(R.string.error_ai_bad_output);
            case "ai_refused" -> string(R.string.error_ai_refused);
            case "ai_unsupported" -> string(R.string.error_ai_unsupported);
            case "ai_balance_empty" -> string(R.string.error_ai_balance_empty);
            case "ai_key_no_funds" -> string(R.string.error_ai_key_no_funds);
            case "ai_key_rejected" -> string(R.string.error_ai_key_rejected);
            case "approval_invalid" -> string(R.string.error_approval_invalid);
            case "approval_not_pending", "suggestion_not_pending" -> string(R.string.error_approval_not_pending);
            case "assistant_busy" -> string(R.string.error_assistant_busy);
            case "assistant_off" -> string(R.string.error_assistant_off);
            case "assistant_peer_off" -> string(R.string.error_assistant_peer_off);
            case "auto_translation_off" -> string(R.string.error_auto_translation_off);
            case "translation_language_unknown" -> string(R.string.error_translation_language_unknown);
            case "translation_provider_unavailable", "translation_channel_unavailable" -> string(R.string.error_translation_provider_unavailable);
            case "translation_invalid_response" -> string(R.string.error_translation_invalid_response);
            case "translation_service_busy" -> string(R.string.error_translation_service_busy);
            case "translation_service_rejected" -> string(R.string.error_translation_service_rejected);
            case "rate_limited", "sender_rate_limited", "workspace_rate_limited", "portal_busy" -> string(R.string.error_rate_limited);
            case "validation_failed", "validation_error", "bad_request" -> validation(problem, detail);
            default -> fallback(status);
        };
        String requestId = problem.optString("request_id", "");
        if (status >= 500 && REQUEST_ID.matcher(requestId).matches()) {
            return string(R.string.error_with_request_id, localized, requestId);
        }
        return localized;
    }

    private static String fileTooLarge(String detail) {
        Matcher limit = MAX_FILE_MB.matcher(detail);
        if (limit.matches()) return string(R.string.error_file_size_limit, limit.group(1));
        return string(R.string.error_file_too_large);
    }

    private static String validation(JSONObject problem, String detail) {
        switch (detail) {
            case "Enter a valid email address.": return string(R.string.error_invalid_email);
            case "The URL must point to a public internet address.": return string(R.string.error_public_address_required);
            case "Add a subject and describe your request.": return string(R.string.error_subject_and_content_required);
            case "Write a reply first.": return string(R.string.error_write_reply_first);
            default: break;
        }
        // Framework validation may attach the submitted value. Only use its known field name.
        JSONArray errors = problem.optJSONArray("errors");
        for (int i = 0; errors != null && i < errors.length(); i++) {
            JSONObject error = errors.optJSONObject(i);
            if (error == null) continue;
            String location = error.optString("location", "");
            String field = switch (location.substring(location.lastIndexOf('.') + 1)) {
                case "email" -> string(R.string.field_email_address);
                case "password", "current_password", "new_password" -> string(R.string.field_password);
                case "name" -> string(R.string.field_name);
                case "subject" -> string(R.string.field_subject);
                case "title" -> string(R.string.field_title);
                case "body", "body_html", "body_text", "text", "message" -> string(R.string.field_content);
                case "phone" -> string(R.string.field_phone_number);
                case "url", "base_url" -> string(R.string.field_url);
                case "attachment_ids" -> string(R.string.field_attachments);
                case "target" -> string(R.string.field_target_language);
                case "status" -> string(R.string.field_status);
                case "priority" -> string(R.string.field_priority);
                case "to" -> string(R.string.field_recipient);
                default -> null;
            };
            if (field != null) return string(R.string.error_field_invalid, field);
        }
        return string(R.string.error_invalid_input);
    }

    private static String fallback(int status) {
        if (status >= 500) return string(R.string.error_service_unavailable);
        return switch (status) {
            case 400, 422 -> string(R.string.error_invalid_input);
            case 401 -> string(R.string.error_session_expired);
            case 402 -> string(R.string.error_plan_or_balance);
            case 403 -> string(R.string.error_forbidden);
            case 404 -> string(R.string.error_not_found);
            case 409 -> string(R.string.error_conflict);
            case 413 -> string(R.string.error_file_too_large);
            case 415 -> string(R.string.error_unsupported_media);
            case 429 -> string(R.string.error_rate_limited);
            case 499 -> string(R.string.error_request_canceled);
            default -> string(R.string.error_request_failed, status);
        };
    }
}
