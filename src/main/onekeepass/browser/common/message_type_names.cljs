(ns onekeepass.browser.common.message-type-names)


;; Used as message types for the message send from content to background

#_(def INPUT_ICON_CLICKED "INPUT_ICON_CLICKED")

(def GET_ENTRY_LIST "Sends this message to get entry summaries for the url" "GET_ENTRY_LIST")

(def CONTENT_SCRIPT_LOADING "CONTENT_SCRIPT_LOADING")

(def CONTENT_LOGIN_FIELDS_IDENTIFIED "CONTENT_LOGIN_FIELDS_IDENTIFIED")

(def ENTRY_SELECTED "The selected entry uuid is sent to get details" "ENTRY_SELECTED")

(def GET_CUSTOM_ICON "GET_CUSTOM_ICON")

(def START_ASSOCIATION "START_ASSOCIATION")

;; Asks whether the connected desktop app can fill 2FA codes. The answer comes back
;; through the sendMessage response callback
(def OTP_FILL_SUPPORT "OTP_FILL_SUPPORT")


;; Used as message types for the message send from background to content

(def SHOW_ENTRY_LIST "SHOW_ENTRY_LIST")

(def BACKGROUND_ERROR "BACKGROUND_ERROR")

(def POPUP_ACTION "POPUP_ACTION")

(def CONTENT_FRAME_ID "CONTENT_FRAME_ID")

(def NO_BROWSER_ENABLED_DB "NO_BROWSER_ENABLED_DB")

(def NO_MATCHING_ENTRIES "NO_MATCHING_ENTRIES")

(def SELECTED_ENTRY_DETAIL "SELECTED_ENTRY_DETAIL")

;; Whether the login field's entry list has anything to show, sent when no list is
;; shown: the request was automatic, or only asked for the status. The content
;; script shows it on the okp icon. Key :reason is one of "available", "no-db",
;; "no-match" or "not-connected"
(def ENTRY_LIST_STATUS "ENTRY_LIST_STATUS")

;; Whether the app has anything to fill on the tab's page, sent to the toolbar popup
;; after it opened. Key :reason is "available", "no-db" or "no-match" as in
;; ENTRY_LIST_STATUS
(def POPUP_DB_STATUS "POPUP_DB_STATUS")

;; The current 2FA code of the entry picked from a code field's list
(def SELECTED_ENTRY_OTP "SELECTED_ENTRY_OTP")

(def CUSTOM_ICON_LOADED "CUSTOM_ICON_LOADED")

(def IFRAME_POPUP_ACTION_INITIATE "IFRAME_POPUP_ACTION_INITIATE")

;; Passkey (WebAuthn) message types — background <-> content
(def SHOW_PASSKEY_LIST "SHOW_PASSKEY_LIST")

(def NO_MATCHING_PASSKEYS "NO_MATCHING_PASSKEYS")

;; Passkey creation popup — background -> content -> iframe -> content -> background
(def SHOW_PASSKEY_CREATE_POPUP "SHOW_PASSKEY_CREATE_POPUP")
(def CLOSE_PASSKEY_CREATE_POPUP "CLOSE_PASSKEY_CREATE_POPUP")
(def RESIZE_IFRAME_PASSKEY_CREATE "RESIZE_IFRAME_PASSKEY_CREATE")
(def PASSKEY_CREATE_CONFIRMED "PASSKEY_CREATE_CONFIRMED")
(def PASSKEY_CREATE_CANCELLED "PASSKEY_CREATE_CANCELLED")
(def PASSKEY_USE_BROWSER "PASSKEY_USE_BROWSER")
(def CLOSE_PASSKEY_POPUP "CLOSE_PASSKEY_POPUP")
(def PASSKEY_GET_CANCELLED    "PASSKEY_GET_CANCELLED")

;; Passkey creation multi-step flow — DB → Group → Entry
(def PASSKEY_DB_CHOSEN      "PASSKEY_DB_CHOSEN")      ;; iframe→content→bg: DB selected, fetch groups
(def SHOW_PASSKEY_GROUPS    "SHOW_PASSKEY_GROUPS")    ;; bg→content→iframe: group list for chosen DB
(def PASSKEY_GROUP_CHOSEN   "PASSKEY_GROUP_CHOSEN")   ;; iframe→content→bg: group selected, fetch entries
(def SHOW_PASSKEY_ENTRIES   "SHOW_PASSKEY_ENTRIES")   ;; bg→content→iframe: entry list for chosen group
(def PASSKEY_CREATE_SUCCESS "PASSKEY_CREATE_SUCCESS") ;; bg→content→iframe: passkey saved successfully

;; Passkey relay — MAIN world <-> isolated world <-> background
;; MAIN world → isolated world → background (via window.postMessage then chrome.runtime.sendMessage)
(def OKP_PASSKEY_CREATE "OKP_PASSKEY_CREATE")
(def OKP_PASSKEY_GET "OKP_PASSKEY_GET")
(def OKP_PASSKEY_ABORT "OKP_PASSKEY_ABORT")
;; background → isolated world → MAIN world (via tabs.sendMessage then window.postMessage)
(def OKP_PASSKEY_RESOLVE_CREATE "OKP_PASSKEY_RESOLVE_CREATE")
(def OKP_PASSKEY_RESOLVE_GET "OKP_PASSKEY_RESOLVE_GET")
(def OKP_PASSKEY_REJECT "OKP_PASSKEY_REJECT")
;; background → isolated world → MAIN world: delegate the pending request to the original navigator.credentials.create()
(def OKP_PASSKEY_BROWSER_DEFAULT "OKP_PASSKEY_BROWSER_DEFAULT")

;;;;

;; Settings popup message types — main popup iframe → content → popup-host
(def SHOW_SETTINGS_POPUP "SHOW_SETTINGS_POPUP")
(def CLOSE_SETTINGS_POPUP "CLOSE_SETTINGS_POPUP")
(def RESIZE_IFRAME_SETTINGS "RESIZE_IFRAME_SETTINGS")

;; Main popup iframe → background: add or remove the current site in the
;; disabled-sites list of okp-settings
(def TOGGLE_SITE_DISABLED "TOGGLE_SITE_DISABLED")

(def REDETECT_FIELDS "REDETECT_FIELDS")

(def RECONNECT_APP "RECONNECT_APP")

;; Message types for content <-> iframe communication
(def CLOSE_POPUP "CLOSE_POPUP")

(def CLOSE_ENTRY_LIST_POPUP "CLOSE_ENTRY_LIST_POPUP")

(def RESIZE_IFRAME_ENTRY_LIST "RESIZE_IFRAME_ENTRY_LIST")

(def RESIZE_IFRAME_MAIN_POPUP "RESIZE_IFRAME_MAIN_POPUP")

(def RESIZE_IFRAME_MSG_POPUP "RESIZE_IFRAME_MSG_POPUP")

(def INIT_PORT "INIT_PORT")

(def MSG_BOX_MESSAGE "MSG_BOX_MESSAGE")


;; Deprecate
;; Messages from iframe to background

(def LAUNCHING_POPUP "LAUNCHING_POPUP")

(def CONNECTION_STATE_INFO "CONNECTION_STATE_INFO")




