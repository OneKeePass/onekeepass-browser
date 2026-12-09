(ns onekeepass.browser.content.events.messaging
  (:require
   [applied-science.js-interop :as j]
   [onekeepass.browser.common.message-type-names :refer [BACKGROUND_ERROR
                                                         CLOSE_PASSKEY_POPUP
                                                         CONTENT_FRAME_ID
                                                         CONTENT_LOGIN_FIELDS_IDENTIFIED
                                                         CONTENT_SCRIPT_LOADING
                                                         CUSTOM_ICON_LOADED
                                                         ENTRY_LIST_STATUS
                                                         ENTRY_SELECTED
                                                         GET_CUSTOM_ICON
                                                         GET_ENTRY_LIST
                                                         IFRAME_POPUP_ACTION_INITIATE
                                                         NO_BROWSER_ENABLED_DB
                                                         NO_MATCHING_ENTRIES
                                                         NO_MATCHING_PASSKEYS
                                                         OKP_PASSKEY_ABORT
                                                         OKP_PASSKEY_BROWSER_DEFAULT
                                                         OKP_PASSKEY_CREATE
                                                         OKP_PASSKEY_GET
                                                         OKP_PASSKEY_REJECT
                                                         OKP_PASSKEY_RESOLVE_CREATE
                                                         OTP_FILL_SUPPORT
                                                         OKP_PASSKEY_RESOLVE_GET
                                                         PASSKEY_CREATE_CANCELLED
                                                         PASSKEY_CREATE_CONFIRMED
                                                         PASSKEY_USE_BROWSER
                                                         PASSKEY_GET_CANCELLED
                                                         PASSKEY_CREATE_SUCCESS
                                                         PASSKEY_DB_CHOSEN
                                                         PASSKEY_GROUP_CHOSEN
                                                         POPUP_ACTION
                                                         POPUP_DB_STATUS
                                                         RECONNECT_APP
                                                         REDETECT_FIELDS
                                                         SELECTED_ENTRY_DETAIL
                                                         SELECTED_ENTRY_OTP
                                                         SHOW_ENTRY_LIST
                                                         SHOW_PASSKEY_CREATE_POPUP
                                                         SHOW_PASSKEY_ENTRIES
                                                         SHOW_PASSKEY_GROUPS
                                                         SHOW_PASSKEY_LIST
                                                         START_ASSOCIATION]]
   [onekeepass.browser.common.utils :as u :refer [okp-println]]
   [onekeepass.browser.content.events.common :as cmn-event]
   [onekeepass.browser.content.inject.db-icons :as db-icons]
   [re-frame.core :refer [dispatch reg-event-fx reg-fx reg-sub subscribe]]))


;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;  Handles incoming messages from background  ;;;;;;;;;;;;;;;;
(defn register-message-handlers
  "Called to register callback functions of messages received by
   the content script either from background or popup scripts
   The arg 'handlers' is a map where keys are message-type and values are callback functions
   May be called more than once (always-on handlers first, login-detection
   handlers later when the site is not disabled); the maps are merged
   "
  [handlers]
  ;; We store these handlers in app-db for later use in various re-frame events
  (dispatch [:register-message-handlers handlers]))

(defn register-message-listener
  "Called onetime from the content script's init to receive the messages
   from background or popup scripts"
  []
  (js/chrome.runtime.onMessage.addListener
   (fn [message _sender _send-response-fn]
     #_(okp-console-log "Received RAW messsage" message "from sender" sender)
     (let [{:keys [message-type] :as message-data} (js->clj message :keywordize-keys true)]
       #_(okp-println "The message-data is " message-data)

       (condp = (when (or (nil? (:expected-passkey-origin message-data))
                         (= (:expected-passkey-origin message-data) (.-origin js/location)))
                  message-type)
         nil nil

         ;; Background sends this message on receving matched entries
         ;; message-data a map with keys [message-type matched-entries]
         ;; The 'dispatch' event in turn calls the previously registered message handler
         SHOW_ENTRY_LIST
         (dispatch [:matched-entries-loaded message-data])

         ;; Background tells whether the login field's entry list has anything to
         ;; show; the registered handler shows it on the okp icon
         ENTRY_LIST_STATUS
         (dispatch [:common/execute-message-handler ENTRY_LIST_STATUS message-data])

         ;; Whether the app has anything to fill on this page, for the toolbar popup
         POPUP_DB_STATUS
         (dispatch [:common/execute-message-handler POPUP_DB_STATUS message-data])

         ;; Background sends this when the WebAuthn get flow has matching passkeys to display
         SHOW_PASSKEY_LIST
         (dispatch [:passkey-list-loaded message-data])

         ;; Background sends this to show the passkey creation DB-picker popup
         SHOW_PASSKEY_CREATE_POPUP
         (dispatch [:received-passkey-create-data message-data])

         ;; Background sends group list after user picked a DB
         SHOW_PASSKEY_GROUPS
         (dispatch [:received-passkey-groups message-data])

         ;; Background sends entry list after user picked a group
         SHOW_PASSKEY_ENTRIES
         (dispatch [:received-passkey-entries message-data])

         ;; Background notifies that passkey was saved successfully
         PASSKEY_CREATE_SUCCESS
         (dispatch [:received-passkey-create-success])

         NO_BROWSER_ENABLED_DB
         (dispatch [:received-no-browser-enabled-db message-data])

         NO_MATCHING_ENTRIES
         (dispatch [:received-no-matching-entries message-data])

         NO_MATCHING_PASSKEYS
         (dispatch [:received-no-matching-passkeys message-data])

         SELECTED_ENTRY_DETAIL
         (when (and (string? (:expected-fill-origin message-data))
                    (= (:expected-fill-origin message-data) (.-origin js/window.location)))
           (dispatch [:received-seleted-entry-basic-info message-data]))

         ;; Bound to the frame's origin like the password reply above
         SELECTED_ENTRY_OTP
         (when (and (string? (:expected-fill-origin message-data))
                    (= (:expected-fill-origin message-data) (.-origin js/window.location)))
           (dispatch [:received-selected-entry-otp message-data]))

         CUSTOM_ICON_LOADED
         (dispatch [:received-custom-icon-loaded message-data])

         ;; Receives any error happened on the background script
         ;; The 'dispatch' event in turn calls the previously registered error handler
         BACKGROUND_ERROR
         (dispatch [:received-background-error message-data])

         ;; User clicked the redetect button in the popup message box
         REDETECT_FIELDS
         (dispatch [:received-redetect-fields-message message-data])
         #_(okp-println "Redetect fields handler is not ready")

         ;; Content script receives the frame id
         CONTENT_FRAME_ID
         (dispatch [:received-content-frame-id (:frame-id message-data)])

         ;; Typically background script sends this message when user clicks on the browser action
         ;; Also the background may send this message without user action based various conditions
         POPUP_ACTION
         (dispatch [:popup-action/message-received message-data])
         
         IFRAME_POPUP_ACTION_INITIATE
         (dispatch [:common/execute-message-handler IFRAME_POPUP_ACTION_INITIATE {}])

         ;; Complete the pending WebAuthn call in the page's MAIN world.
         OKP_PASSKEY_RESOLVE_CREATE
         (let [{:keys [request-id credential-json]} message-data]
           (js/window.postMessage
            (clj->js {:type          "OKP_PASSKEY_RESOLVE_CREATE"
                      :requestId     request-id
                      :credentialJson credential-json})
            (.-origin js/location)))

         OKP_PASSKEY_RESOLVE_GET
         (let [{:keys [request-id credential-json]} message-data]
           (js/window.postMessage
            (clj->js {:type          "OKP_PASSKEY_RESOLVE_GET"
                      :requestId     request-id
                      :credentialJson credential-json})
            (.-origin js/location)))

         OKP_PASSKEY_REJECT
         (let [{:keys [request-id error-name error-message]} message-data]
           (dispatch [:close-passkey-popup request-id])
           (js/window.postMessage
            (clj->js {:type      "OKP_PASSKEY_REJECT"
                      :requestId request-id
                      :name      error-name
                      :message   (or error-message "Operation not allowed")})
            (.-origin js/location)))

         OKP_PASSKEY_BROWSER_DEFAULT
         (let [request-id (:request-id message-data)]
           (dispatch [:close-passkey-popup request-id])
           (js/window.postMessage #js {:type OKP_PASSKEY_BROWSER_DEFAULT :requestId request-id}
                                  (.-origin js/location)))

         (okp-println "Content script received unhandled message" message-data))))))

(defn register-passkey-relay []
  (let [origin (.-origin js/location)]
    (.addEventListener
     js/window "message"
     (fn [^js event]
       (when (and (identical? (.-source event) js/window) (= (.-origin event) origin))
         (let [^js data (.-data event)
               type (when data (.-type data))]
           (when (#{OKP_PASSKEY_CREATE OKP_PASSKEY_GET OKP_PASSKEY_ABORT} type)
             (-> (js/chrome.runtime.sendMessage
                  (clj->js {:message-type type
                            :request-id (.-requestId data)
                            :options-json (.-optionsJson data)}))
                 (.catch (fn [_]
                           (js/window.postMessage
                            #js {:type OKP_PASSKEY_BROWSER_DEFAULT :requestId (.-requestId data)}
                            origin)))))))))
    (js/window.postMessage #js {:type "OKP_PASSKEY_READY"} origin)))

;;;;;;;;;;;;;;;;;;;;;;;;  Messages from content to background script ;;;;;;;;;;;;;;;;;;;;;;;

#_(defn send-input-icon-clicked
    "Called to send a message to the backend when user clicks the okp icon.
   The backend script in turn gets the entry list matching the page url
   "
    []
    (dispatch [:send-input-icon-clicked]))

(defn send-get-entry-list
  "Called to send a message to the backend to get the entry list matching the page url.
   user-initiated? is true when triggered by an explicit user action (clicking the OKP
   field icon) and false for automatic triggers (input focus/typing). The background
   uses this to decide whether to show the connect dialog when the app is not connected:
   only user-initiated requests prompt to connect, so automatic focus does not nag."
  ([]
   (send-get-entry-list false))
  ([user-initiated?]
   (dispatch [:send-get-entry-list user-initiated? :login])))

(defn send-entry-list-status-query
  "Asks only whether the login field's entry list has anything to show. Used when
   the page focused the field itself: no list opens, the reply sets the icon's
   status (ENTRY_LIST_STATUS)"
  []
  (dispatch [:send-get-entry-list false :login true]))

(defn send-get-otp-entry-list
  "As send-get-entry-list, for a 2FA code field: asks for the site's entries that
   have a TOTP code"
  [user-initiated?]
  (dispatch [:send-get-entry-list user-initiated? :otp]))

(defn send-otp-fill-support-query
  "Asks the background whether the connected app can fill 2FA codes.
   'on-response' is called with true or false; no answer counts as false"
  [on-response]
  (js/chrome.runtime.sendMessage
   (clj->js {:message-type OTP_FILL_SUPPORT})
   (fn [response]
     ;; Touching lastError avoids 'Unchecked runtime.lastError' console noise
     (let [_ js/chrome.runtime.lastError]
       (on-response (boolean (and response (j/get response :supported))))))))

(defn send-entry-selected [db-key entry-uuid]
  (dispatch [:send-entry-selected db-key entry-uuid @(subscribe [:selection-id])])
  #_(js/chrome.runtime.sendMessage  (clj->js {:message-type ENTRY_SELECTED
                                              :db-key db-key
                                              :entry-uuid entry-uuid})))

(defn send-get-custom-icon [db-key custom-icon-uuid]
  (dispatch [:send-get-custom-icon db-key custom-icon-uuid]))

(defn send-content-script-loading
  "Notifies the background that this frame's content script is loading.
   The background responds with whether the user has disabled this site
   (checked against the top-level tab url) and the on-response callback
   is called with that boolean. Fails open: a missing response (e.g
   transient background error) is treated as not disabled"
  [on-response]
  #_(okp-println "send-content-script-loading is called ... ")
  (js/chrome.runtime.sendMessage
   (clj->js {:message-type CONTENT_SCRIPT_LOADING})
   (fn [response]
     ;; Touching lastError avoids 'Unchecked runtime.lastError' console noise
     (let [_ js/chrome.runtime.lastError]
       (on-response (boolean (and response (j/get response :site-disabled))))))))

(defn send-login-fields-identified [fields-info]
  ;; fields-info is empty at this time
  (js/chrome.runtime.sendMessage  (clj->js {:message-type CONTENT_LOGIN_FIELDS_IDENTIFIED
                                            :fields-info fields-info})))

(defn send-redetect-fields 
  "Called from popup box. A message is sent to the background which in turn sends 
  the redetect message to an appropriate content script belonging to the current tab" 
  []
  (js/chrome.runtime.sendMessage  (clj->js {:message-type REDETECT_FIELDS})))

(defn send-reconnect-app []
  (okp-println "send-reconnect-app is called ... ")
  (js/chrome.runtime.sendMessage  (clj->js {:message-type RECONNECT_APP})))

(defn send-start-association []
  (okp-println "send-start-association is called ... ")
  (js/chrome.runtime.sendMessage  (clj->js {:message-type START_ASSOCIATION})))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;; content re-frame events   ;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn hide-entry-list []
  (dispatch [:hide-entry-list]))

;; The clickjacking hardening UX: called from the fill path when an existing
;; login field was skipped (hidden / covered at fill time). Shows the shared
;; msg-box popup with a small note so a partial fill is understandable.
(defn show-fields-not-filled-message []
  (dispatch [:show-fields-not-filled-message]))

(defn fields-not-filled []
  (subscribe [:fields-not-filled]))

(defn background-error []
  (subscribe [:background-error]))

(defn no-browser-enabled-db []
  (subscribe [:no-browser-enabled-db]))

(defn no-matching-entries []
  (subscribe [:no-matching-entries]))

(defn no-matching-recent-url []
  (subscribe [:no-matching-recent-url]))

(defn matched-entries []
  (subscribe [:matched-entries]))

(defn entry-list-fixed-position
  "True when the entry list popup should render at a fixed position in this (main)
   frame because the login fields are inside a cross-origin sub-frame"
  []
  (subscribe [:entry-list-fixed-position]))

(defn entry-selection-done
  "Flag determines whether to show the popup entry list or not"
  []
  (subscribe [:entry-selection-done]))

(defn reset-background-error []
  (dispatch [:reset-background-error]))

;; The arg 'handlers' is a map where keys are message-type and values are callback functions
;; Merged (not replaced) as the handlers are registered in two steps
(reg-event-fx
 :register-message-handlers
 (fn [{:keys [db]} [_event-id handlers]]
   {:db (-> db (update :message-handlers merge handlers))}))

#_(reg-event-fx
   :send-input-icon-clicked
   (fn [{:keys [_db]} [_event-id]]
     {:fx [[:common/send-bg-message-regfx {:message-type INPUT_ICON_CLICKED}]]}))

(reg-event-fx
 :send-get-entry-list
 (fn [{:keys [_db]} [_event-id user-initiated? list-kind status-only?]]
   {:fx [[:common/send-bg-message-regfx (cond-> {:message-type GET_ENTRY_LIST
                                                 :user-initiated (boolean user-initiated?)}
                                          (= list-kind :otp) (assoc :list-kind "otp")
                                          status-only? (assoc :status-only true))]]}))

;; Sends a message to the background to get basic entry detail for the selected entry uuid
(reg-event-fx
 :send-entry-selected
 (fn [{:keys [db]} [_event-id db-key entry-uuid selection-id passkey-request-id]]
   {:db (-> db (assoc-in [:entry-selected-done] true))
    :fx [[:common/send-bg-message-regfx {:message-type ENTRY_SELECTED
                                         :db-key db-key
                                         :selection-id selection-id
                                         :passkey-request-id passkey-request-id
                                         :entry-uuid entry-uuid}]]}))

(reg-event-fx
 :send-get-custom-icon
 (fn [{:keys [_db]} [_event-id db-key custom-icon-uuid]]
   {:fx [[:common/send-bg-message-regfx {:message-type GET_CUSTOM_ICON
                                         :db-key db-key
                                         :custom-icon-uuid custom-icon-uuid}]]}))

;; Stores passkey-create-data in app-db and calls the registered SHOW_PASSKEY_CREATE_POPUP handler
(reg-event-fx
 :received-passkey-create-data
 (fn [{:keys [db]} [_event-id {:keys [message-type passkey-create-data request-id]}]]
   {:db (-> db (assoc :passkey-create-data (assoc passkey-create-data :request-id request-id)
                     :passkey-popup-id request-id))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}))

(reg-event-fx
 :close-passkey-popup
 (fn [{:keys [db]} [_ request-id]]
   (when (= request-id (:passkey-popup-id db))
     {:db (dissoc db :passkey-popup-id)
      :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers CLOSE_PASSKEY_POPUP]) nil]]]})))

(reg-event-fx
 :send-passkey-create-confirmed
 (fn [_ [_ selection]]
   {:fx [[:common/send-bg-message-regfx (assoc selection :message-type PASSKEY_CREATE_CONFIRMED)]]}))

(reg-event-fx
 :send-passkey-create-cancelled
 (fn [{:keys [db]} [_ request-id]]
   {:fx [[:common/send-bg-message-regfx {:message-type PASSKEY_CREATE_CANCELLED
                                         :passkey-request-id (or request-id (:passkey-popup-id db))}]]}))

(reg-event-fx
 :send-passkey-get-cancelled
 (fn [{:keys [db]} [_]]
   {:fx [[:common/send-bg-message-regfx {:message-type PASSKEY_GET_CANCELLED
                                         :passkey-request-id (:passkey-popup-id db)}]]}))

(reg-event-fx
 :send-passkey-use-browser
 (fn [_ [_ request-id]]
   {:fx [[:common/send-bg-message-regfx {:message-type PASSKEY_USE_BROWSER
                                         :passkey-request-id request-id}]]}))

(reg-event-fx
 :send-passkey-db-chosen
 (fn [_ [_ selection]]
   {:fx [[:common/send-bg-message-regfx (assoc selection :message-type PASSKEY_DB_CHOSEN)]]}))

(reg-event-fx
 :send-passkey-group-chosen
 (fn [_ [_ selection]]
   {:fx [[:common/send-bg-message-regfx (assoc selection :message-type PASSKEY_GROUP_CHOSEN)]]}))

;; Stores passkey groups in app-db and calls the registered SHOW_PASSKEY_GROUPS handler
(reg-event-fx
 :received-passkey-groups
 (fn [{:keys [db]} [_event-id {:keys [message-type groups]}]]
   {:db (assoc db :passkey-groups groups)
    :fx [[:execute-message-handler-regfx [(get-in db [:iframe-message-handlers message-type]) nil]]]}))

;; Stores passkey entries in app-db and calls the registered SHOW_PASSKEY_ENTRIES handler
(reg-event-fx
 :received-passkey-entries
 (fn [{:keys [db]} [_event-id {:keys [message-type entries]}]]
   {:db (assoc db :passkey-entries entries)
    :fx [[:execute-message-handler-regfx [(get-in db [:iframe-message-handlers message-type]) nil]]]}))

;; Calls the registered PASSKEY_CREATE_SUCCESS handler (forwards success notification to iframe)
(reg-event-fx
 :received-passkey-create-success
 (fn [{:keys [db]} [_event-id]]
   {:fx [[:execute-message-handler-regfx [(get-in db [:iframe-message-handlers PASSKEY_CREATE_SUCCESS]) nil]]]}))

#_(reg-event-fx
   :send-input-icon-clicked
   (fn [{:keys [db]} [_event-id]]
     (let [previous-no-matching-entries (get-in db [:no-matching-entries])]
       ;; Need to ensure that we do not popup again and again when there is no matching entries
       ;; We use this flag that was set in the last call
       (if-not previous-no-matching-entries
         {:fx [[:common/send-bg-message-regfx {:message-type INPUT_ICON_CLICKED}]]}
         {}))))

;; Called on receiving the message-type SHOW_ENTRY_LIST which in turn calls the callback fn
(reg-event-fx
 :matched-entries-loaded
 (fn [{:keys [db]} [_event-id {:keys [message-type matched-entries fixed-position
                                      fill-target-origin top-origin selection-id]}]]
   ;; matched-entries is a vec of map from vec of struct 'MatchedDbEntries'
   ;; fixed-position is true when the login fields are in a sub-frame and the popup
   ;; is rendered in this (main) frame at a fixed location instead of anchored to an input
   ;; fill-target-origin / top-origin: shown in the popup so the user sees which
   ;; origin the credential is filled into (#6)
   {:db (-> db
            (assoc-in [:entry-selected-done] false)
            (assoc-in [:matched-entries] matched-entries)
            (assoc :selection-id selection-id)
            (dissoc :passkey-request-id)
            (assoc-in [:entry-list-fixed-position] fixed-position)
            (assoc-in [:fill-target-origin] fill-target-origin)
            (assoc-in [:top-origin] top-origin)
            (assoc-in [:no-browser-enabled-db] false)
            (assoc :no-matching-entries false)
            (assoc :fields-not-filled false)
            (assoc-in [:no-matching-recent-url] nil))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]
         ;; A list is shown, so the icon is back to its normal look
         [:execute-message-handler-regfx [(get-in db [:message-handlers ENTRY_LIST_STATUS]) {:reason "available"}]]]}))

;; Called on receiving SHOW_PASSKEY_LIST from the background (WebAuthn get flow).
;; Stores passkey summaries under the shared :matched-entries key and calls the
;; registered SHOW_PASSKEY_LIST handler (create-passkey-list-popup).
(reg-event-fx
 :passkey-list-loaded
 (fn [{:keys [db]} [_event-id {:keys [message-type matched-entries request-id]}]]
   {:db (-> db
            (assoc :matched-entries matched-entries
                   :passkey-request-id request-id :passkey-popup-id request-id)
            (dissoc :selection-id :fill-target-origin :top-origin))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}))

;; Entry list mui box is hidden (shadow dom host removed)
(reg-event-fx
 :hide-entry-list
 (fn [{:keys [db]} [_event_id]]
   {:db (-> db (assoc-in [:entry-selected-done] true))}))

;; Reuse the msg-box popup (the same one used for NO_MATCHING_ENTRIES) to
;; tell the user some login fields were skipped because they were hidden or
;; covered at fill time. We reset the other msg-box flags so the popup shows
;; only this note, then call the registered msg-box handler to launch it.
(reg-event-fx
 :show-fields-not-filled-message
 (fn [{:keys [db]} [_event-id]]
   {:db (-> db
            (assoc :fields-not-filled true)
            (assoc :no-matching-entries false)
            (assoc-in [:no-matching-recent-url] nil)
            (assoc-in [:no-browser-enabled-db] false)
            (assoc :no-matching-passkeys false))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers NO_MATCHING_ENTRIES]) nil]]]}))

;; Called when message NO_BROWSER_ENABLED_DB from background is received
(reg-event-fx
 :received-no-browser-enabled-db
 (fn [{:keys [db]} [_event-id {:keys [message-type]}]]
   {:db (-> db (assoc :no-browser-enabled-db true)
            ;; Reset any previous flag of no matching to be sure we handle only no db error
            (assoc :no-matching-entries false)
            (assoc :fields-not-filled false)
            (assoc-in [:no-matching-recent-url] nil))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}))

;; Called when message NO_MATCHING_ENTRIES is received from background
(reg-event-fx
 :received-no-matching-entries
 (fn [{:keys [db]} [_event-id {:keys [message-type url]}]]

   {:db (-> db (assoc :no-matching-entries true)
            (assoc-in [:no-matching-recent-url] url)
            (assoc :fields-not-filled false)
            (assoc-in [:no-browser-enabled-db] false))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}

   #_(let [recent-url (get-in db [:no-matching-recent-url])]
       ;; We use no-matching-recent-url so that we do not call message popup
       ;; more than once if an entry matching this url is not found
       (if (= recent-url url)
         {}
         {:db (-> db (assoc :no-matching-entries true)
                  (assoc-in [:no-matching-recent-url] url)
                  (assoc-in [:no-browser-enabled-db] false))
          :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}))))

;; Called when NO_MATCHING_PASSKEYS is received from background (no saved passkeys for this site)
(reg-event-fx
 :received-no-matching-passkeys
 (fn [{:keys [db]} [_event-id {:keys [message-type]}]]
   {:db (assoc db :no-matching-passkeys true)
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) nil]]]}))

;; {:message-type SELECTED_ENTRY_DETAIL, :basic-entry-info {:username jim12@gmail.com, :password _7K$m{8/}}
(reg-event-fx
 :received-seleted-entry-basic-info
 (fn [{:keys [db]} [_event-id {:keys [message-type basic-entry-info]}]]
   {;; :db (-> db (assoc :seleted-entry-basic-info basic-entry-info))
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) basic-entry-info]]]}))

(reg-event-fx
 :received-selected-entry-otp
 (fn [{:keys [db]} [_event-id {:keys [message-type otp-code]}]]
   {:fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type]) otp-code]]]}))

(reg-event-fx
 :received-custom-icon-loaded
 (fn [{:keys [db]} [_event-id {:keys [message-type] :as message-data}]]
   (db-icons/cache-custom-icon! message-data)
   {:fx [[:execute-message-handler-regfx [(get-in db [:iframe-message-handlers message-type]) message-data]]]}))

;; Not yet used

;; The content script calls the background script to do some action and 
;; this event is called when there is some error in the background script 
(reg-event-fx
 :received-background-error
 (fn [{:keys [db]} [_event-id  {:keys [message-type message connection-state association-id]}]]
   (okp-println "received-background-error message is " message)
   ;; TODO The error should be reset to nil after use's action on that error
   {:db (-> db
            (cmn-event/set-app-db-connection-state connection-state association-id)
            (assoc-in [:background-error] message))
    ;; Show error popup in the content script 
    :fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type])]]]}))

(reg-event-fx
 :reset-background-error
 (fn [{:keys [db]} [_event-id]]
   {:db (-> db (assoc-in [:background-error] nil))}))

;; (def content-frame-id-holding (atom nil))

(reg-event-fx
 :received-content-frame-id
 (fn [{:keys [db]} [_event_id frame-id]]
   #_(okp-println "Setting content-frame-id-holding " frame-id)
   ;;  (reset! content-frame-id-holding frame-id)
   {:db (assoc db :content-frame-id frame-id)}))

(reg-event-fx
 :received-redetect-fields-message
 (fn [{:keys [db]} [_event-id  {:keys [message-type  _connection-state]}]]
   {:fx [[:execute-message-handler-regfx [(get-in db [:message-handlers message-type])]]]}))

;; Calls the previously registered handler(callback fns) for a message-type
(reg-fx
 :execute-message-handler-regfx
 (fn [[handler args]]
   #_(okp-console-log "Going to call handler" handler)

   ;; args is an optional map to pass any arguments to the handler
   ;; The structure of this map is specific to the handler
   (when handler
     (handler args))))

(reg-sub
 :no-browser-enabled-db
 (fn [db [_event-id]]
   (-> db (get :no-browser-enabled-db))))

(reg-sub
 :no-matching-entries
 (fn [db [_event-id]]
   (-> db (get :no-matching-entries))))

(reg-sub
 :no-matching-recent-url
 (fn [db [_event-id]]
   (-> db (get :no-matching-recent-url))))

(reg-sub
 :fields-not-filled
 (fn [db [_event-id]]
   (-> db (get :fields-not-filled))))

(reg-sub
 :selection-id
 (fn [db _]
   (:selection-id db)))

(reg-sub
 :matched-entries
 (fn [db [_event-id]]
   (-> db (get-in [:matched-entries]))))

(reg-sub
 :entry-list-fixed-position
 (fn [db [_event-id]]
   (-> db (get-in [:entry-list-fixed-position]))))

(reg-sub
 :background-error
 (fn [db [_event-id]]
   (-> db (get-in [:background-error]))))

(reg-sub
 :entry-selection-done
 (fn [db [_event-id]]
   (get-in db [:entry-selected-done])))
