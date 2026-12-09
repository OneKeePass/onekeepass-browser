# Changelog

All notable changes to the OneKeePass Browser Extension are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).


## [1.5.0] - - 2026-12-09

Some changes below need the matching OneKeePass desktop release (0.28.0 or later). They are marked *(desktop 0.28.0+)*.

### Added

- **TOTP code fill.** On a two-step login page, OneKeePass detects the one-time-code field and offers your entries that have a TOTP set up, with the one you just used to sign in listed first. Pick one and the current code is filled in. Only the current code is sent to the browser, never the TOTP secret, and a code is never filled together with the username and password. *(desktop 0.28.0+)*
- **Use your browser's own passkeys too.** When OneKeePass has no matching passkey, is not connected, or has no database open, the request now goes to the browser's normal passkey dialog. A **Use browser passkey** button in the OneKeePass passkey popup lets you switch to it yourself. Passkey requests from embedded frames and from autofill-style (conditional) sign-in also go to the browser. Contributed by Rovart ([#5](https://github.com/OneKeePass/onekeepass-browser/pull/5)).
- **Login field icon shows status.** The OneKeePass icon in a login field is greyed out, with a small amber dot, when there is nothing to fill: the app is not connected, no database is open, or no entry matches the site. Hover over the icon to see why, and click it for details or to connect.
- **More information in the toolbar popup.** The popup now tells you when no database is open (or all open ones are locked) and when no entry matches the current site.

### Changed

- **Entry list opens when you click the field.** The list of matching logins no longer pops up when a page puts the cursor in a login field on its own. Click the field, or the OneKeePass icon, to open it. "No database open" and "no matching entry" messages also appear only when you click the icon.
- **Passkey list opens from the site's passkey button.** The OneKeePass passkey list now appears when you click the site's own passkey sign-in button.
- **Exact site address is preferred.** When an entry is saved for the exact site address (for example `login.example.com`), entries saved for other parts of the same domain are no longer offered on that page. `www.example.com` and `example.com` count as the same site. Choose between this and the previous whole-domain matching in the desktop app under **Settings → Browser Integration**. If an entry you expect is missing, add the site's address to that entry's **Additional URLs**. *(desktop 0.28.0+)*
- **Embedded logins match on their own address.** When a login form is embedded in another site's page (in an iframe), entries are now matched against the embedded form's address instead of the address of the page around it. If an entry no longer shows up for such a page, add the embedded form's address to the entry's **Additional URLs**. Contributed by Rovart ([#3](https://github.com/OneKeePass/onekeepass-browser/pull/3)).
- **Passkey-only entries are left out of the password list.** Entries that hold a passkey but no password are no longer offered for filling a username and password. *(desktop 0.28.0+)*
- **Saving a new passkey pre-selects the database** that is currently active in the desktop app.
- Refreshed look for buttons and for the passkey sign-in and registration popups.

### Fixed

- Better login-field detection and filling on more sites, including:
  - Sites that show the password field only after you enter the user name or customer ID.
  - Sites that disguise the password field as a plain text field until it is focused.
  - Sites that build each login field as its own web component (Shadow DOM), such as State Farm.
  - Sites that showed a "please enter your username" error even after the field was filled, such as Chase.
  - Login pages where the list closed or reopened before a click could select an entry, such as Ally.
  - Login detection on SBI and Reddit.
- The OneKeePass icon is removed when a login field disappears or is hidden, and it stays in place when the page moves or resizes the field (for example floating-label fields). Icon removal contributed by Rovart ([#4](https://github.com/OneKeePass/onekeepass-browser/pull/4)).

### Security

- **Fills are bound to the frame that asked.** A selected entry can only be filled into the same tab, frame and page it was requested from, and each selection can be used only once. Contributed by Rovart ([#3](https://github.com/OneKeePass/onekeepass-browser/pull/3)).

## [1.4.0] - 2026-06-15

### Added

- **Disable OneKeePass on specific sites.** Login-field detection can now be turned off per site. Use the quick **Disable on this site** button in the toolbar popup (with an optional **Include subdomains** choice), or manage the full list under **Settings → Disabled Sites**. Passkey support is unaffected and stays controlled by its own setting.
- **Redetect login fields button.** A button in the popup re-scans the current page for login fields — useful when a login form only appears after interacting with the page.

### Changed

- **Smarter URL matching.** More reliable handling of the current page URL when matching against stored entries. When no entry matches, the extension now suggests adding the site's URL/origin to a login entry's **URL or Additional URLs** field, with a clearer on-screen message.
- **Better login-field detection.** Detects login inputs inside Shadow DOM (including fields deep in a shadow root) and on sites that place their login panel in an iframe (e.g. Charles Schwab). Shows the OneKeePass icon in auto-focused inputs on page load, and skips injecting into irrelevant/blank sub-frames for better performance.
- **Clearer connection status.** The toolbar badge greys out when the desktop app is not connected, clicking the field icon now surfaces the **Connect** prompt, and the repeated "App is not running" message has been reduced.

### Fixed

- Improved handling of non-standard buttons — only falls back to `role=button` when a real button element is not found.
- Fixes for Flutter-based sites.

### Security

- **Clickjacking / autofill hardening** to reduce the risk of credentials being filled into hidden or spoofed fields.

## [1.3.0] - 2026-05-19

### Added

- **Custom icons.** An entry's custom icon stored in the KeePass database is now shown in the extension's entry list.

### Changed

- More robust framed message handling for content-script ↔ background communication.

## [1.2.0] - 2026-04-04

### Added

- **Passkey (WebAuthn/FIDO2) support for Chrome and Firefox.** OneKeePass can now act as a passkey provider, storing and using passkeys directly from your KeePass database:
  - **Registration** — a guided "Save Passkey" popup to choose the database, group, and entry to store a new passkey in.
  - **Sign-in** — a popup listing matching passkeys for the site, with the extension completing authentication.
  - **Enable/disable setting** — a settings dialog to turn passkey support on or off (enabled by default).
  - Helpful messages when no matching passkey is found or no database is open.
- **User guide** documenting setup and usage.

## [1.1.0] - 2026-01-25

### Added

- **Iframe-based popup architecture.** The entry-list, message box, and popup-action UIs now render inside an isolated iframe connected to the content script over a persistent MessageChannel, improving reliability and isolating the UI from host-page styles.

### Security

- Fixed wildcard `*` `targetOrigin` when resolving WebAuthn credentials.
- The native app now validates the `origin` field sent by the extension.
- Scoped the Firefox `host_permissions` instead of granting access to all HTTP/HTTPS URLs, and hardened the encrypted native-messaging channel against replay.
- Fixed a permissive Content Security Policy (`wasm-unsafe-eval`).
- Stricter re-association — no longer auto-allowed based only on the browser name.

## [1.0.0] - 2025-11-06

Initial public release.

### Added

- **Password autofill.** Automatic detection of username and password fields (in both the light DOM and Shadow DOM), with a OneKeePass icon shown inside detected fields.
- **Entry-list popup.** Matching entries from open databases, grouped by database name, with click-to-fill.
- **Encrypted native messaging** to the OneKeePass desktop application (NaCl shared-key encryption), with a one-time pairing/association approval flow.
- **Redetect login fields** action, and draggable entry-list and message popups.
- Localized message texts.
- Chrome and Firefox builds.

[1.5.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.5.0
[1.4.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.4.0
[1.3.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.3.0
[1.2.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.2.0
[1.1.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.1.0
[1.0.0]: https://github.com/jeyasankar/onekeepass-browser-cljs/releases/tag/v1.0.0
