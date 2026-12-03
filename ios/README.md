# HeyKefu for iPhone

The SwiftUI app uses the same API as the web app. Its bundle ID is `sh.opendesk.app`.
See [the native contract](../contracts/native.md) for authentication, push, and client behaviour.

## Hosted Release and local Debug

Release opens HeyKefu directly and allows multiple accounts on that service. Existing
accounts from other servers stay in the Keychain for Debug. Debug uses the Server menu
to connect to a custom instance.

| Release setting | Default |
| --- | --- |
| `OPENDESK_IOS_APP_URL` | `https://heykefu.com/app/` |
| `OPENDESK_IOS_API_URL` | `https://heykefu.com` |
| `OPENDESK_IOS_GATEWAY_URL` | `wss://heykefu.com/socket` |
| `OPENDESK_IOS_SITE_URL` | `https://heykefu.com` |
| `OPENDESK_IOS_DOCS_URL` | `https://heykefu.com/docs/` |
| `OPENDESK_IOS_ASSOCIATED_HOST` | `heykefu.com` |

The web entry is `/app/`. Signed-in links such as `/inbox/` and API requests under
`/v1/` continue to use the domain root.

The Debug simulator uses the Mac’s local app at `http://localhost:5173`, API at
`http://localhost:8080`, realtime at `ws://localhost:4000/socket`, website at
`http://localhost:4321`, and documentation at `http://localhost:4322`.

For a test Release, override these settings at build time. Supply the HTTPS app URL
and API origin, WSS gateway URL and matching associated host together. Universal Links
and passkeys require the host’s Apple App Site Association file to include the
signing team and bundle ID. `OPENDESK_IOS_DISPLAY_NAME`, `OPENDESK_IOS_SUPPORT_EMAIL`
and `OPENDESK_IOS_SOURCE_URL` also accept build-time overrides.

## Build checks

The required CI status builds the app for the simulator in both Debug and
Release configurations. The **iOS** workflow can also run these checks manually.
These builds do not use Apple signing credentials.

## Release to TestFlight

A version tag such as `v0.4.6` uploads the matching iOS build to TestFlight from the
**iOS** workflow, beside the server and desktop release. The release never waits for
it: a signing problem or an Apple outage holds back the iPhone build only, and
re-running the iOS workflow on the tag uploads it later. Apple processes each upload
before testers can install it; external testing follows Apple's beta review rules.

The marketing version is the tag's numeric version (`v0.4.6-beta.1` builds `0.4.6`).
The build number is the iOS workflow's run number and attempt, so a rerun makes a
new build.

Repository Actions settings:

- Variable `IOS_TEAM_ID`: the Apple Developer team that owns `sh.opendesk.app`.
- Secrets `APPLE_API_KEY`, `APPLE_API_KEY_ID` and `APPLE_API_ISSUER`: the App Store
  Connect team API key that also notarizes the desktop apps. `APPLE_API_KEY` holds
  the base64-encoded `.p8`. Uploading and automatic signing need the Admin role, or
  App Manager with access to certificates, identifiers and profiles.

The app record and bundle ID belong to that team. Xcode signs automatically in an
isolated keychain on the runner. The exported app must pass code-signature
verification and carry production push and App Attest entitlements before it is
validated or uploaded.

To check signing without uploading, run the **iOS** workflow on a branch with
`version=0.4.6` and `upload=false`. Leave `version` empty for a simulator build.

Release builds use production push and App Attest entitlements. The server side
(APNs key, App Attest app ids, the app-site association) is in
[push notifications](../docs/src/content/docs/self-hosting/push-notifications.md)
and `deploy/terraform/README.md`.
