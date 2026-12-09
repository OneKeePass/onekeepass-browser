(ns onekeepass.browser.content.iframe.events.iframe-content-messaging
  "
  All things related to send message from iframe to content script and to receive messages from content scripts
  Iframe <-> Content
 "
  (:require
   [applied-science.js-interop :as j]
   [onekeepass.browser.common.message-type-names :refer [CLOSE_ENTRY_LIST_POPUP
                                                         CLOSE_POPUP
                                                         CLOSE_SETTINGS_POPUP
                                                         CUSTOM_ICON_LOADED
                                                         ENTRY_SELECTED
                                                         GET_CUSTOM_ICON
                                                         MSG_BOX_MESSAGE
                                                         PASSKEY_CREATE_CANCELLED
                                                         PASSKEY_CREATE_CONFIRMED
                                                         PASSKEY_USE_BROWSER
                                                         PASSKEY_CREATE_SUCCESS
                                                         PASSKEY_DB_CHOSEN
                                                         PASSKEY_GROUP_CHOSEN
                                                         POPUP_ACTION
                                                         POPUP_DB_STATUS
                                                         RECONNECT_APP
                                                         REDETECT_FIELDS
                                                         SHOW_ENTRY_LIST
                                                         SHOW_PASSKEY_CREATE_POPUP
                                                         SHOW_PASSKEY_ENTRIES
                                                         SHOW_PASSKEY_GROUPS
                                                         SHOW_SETTINGS_POPUP
                                                         START_ASSOCIATION]]
   [onekeepass.browser.common.utils :as u]
   [onekeepass.browser.content.iframe.events.iframe-content-connection :as iframe-content-conn]
   [onekeepass.browser.content.inject.db-icons :as db-icons]
   [re-frame.core :refer [dispatch reg-event-fx reg-sub subscribe]]))


(defn- content-message-handler
  "This is used in iframe to handle the message received from content scripts"
  [message]
  #_(u/okp-console-log "Content message receiced(js):" message)
  #_(u/okp-println "Content message receiced in iframe and js->clj message" (js->clj (j/get-in message [:data]) :keywordize-keys true))
  
  #_(u/okp-println "Content message receiced in iframe and converted" (js->clj message :keywordize-keys true) (js/Object.keys message) (js->clj (j/get-in message [:data]) :keywordize-keys true))

  ;; The simple js->clj works here
  (let [{:keys [message-type] :as message-data} (js->clj (j/get-in message [:data]) :keywordize-keys true)]
    (condp = message-type
      POPUP_ACTION
      (dispatch [:iframe-popup-action/message-received message-data])

      POPUP_DB_STATUS
      (dispatch [:iframe-popup-db-status/message-received message-data])

      ;; All messages are sent from content script using this message type instead of NO_BROWSER_ENABLED_DB etc
      MSG_BOX_MESSAGE
      (dispatch [:iframe-msg-box/message-received message-data])

      SHOW_ENTRY_LIST
      (dispatch [:iframe-matched-entries-loaded message-data])

      CUSTOM_ICON_LOADED
      (db-icons/cache-custom-icon! message-data)

      SHOW_PASSKEY_CREATE_POPUP
      (dispatch [:iframe-passkey-create/message-received message-data])

      SHOW_PASSKEY_GROUPS
      (dispatch [:iframe-passkey-groups/message-received message-data])

      SHOW_PASSKEY_ENTRIES
      (dispatch [:iframe-passkey-entries/message-received message-data])

      PASSKEY_CREATE_SUCCESS
      (dispatch [:iframe-passkey-create/success])

      ;; Else part
      (u/okp-println "Unknown message from content script received" message-data))))


(defn init-content-connection 
  "Sets up a listener to receive a MessageChannel communication port from content side. 
  This port is used then for a bidirection communication"
  []
  #_(u/okp-println "Iframe <-> Content init is called")
  (iframe-content-conn/init-content-connection content-message-handler))

;;;;;;;;;;;;;;;;;;;; Messages to content ;;;;;;;;;;;;;;;;;;;;;;;

(defn close-popup
  "Called to close the message popup. A message is sent from iframe to content for this"
  []
  (iframe-content-conn/send-message-to-content {:message-type CLOSE_POPUP}))

(defn close-entry-list-popup
  "Called to close the entry list popup. A message is sent from iframe to content for this action"
  []
  (iframe-content-conn/send-message-to-content {:message-type CLOSE_ENTRY_LIST_POPUP}))

(defn send-entry-selected
  "A message is sent from iframe to content side whinc in turn handles
  the ENTRY_SELECTED message as done previously"
  [db-key entry-uuid]
  ;; This messsage flow is iframe -> content -> background -> content
  (iframe-content-conn/send-message-to-content {:message-type ENTRY_SELECTED
                                                :db-key db-key
                                                :entry-uuid entry-uuid
                                                :selection-id @(subscribe [:iframe-selection-id])
                                                :passkey-request-id @(subscribe [:iframe-passkey-request-id])}))

(defn send-get-custom-icon [db-key custom-icon-uuid]
  (u/okp-println "Sending from content to iframe GET_CUSTOM_ICON message")
  (iframe-content-conn/send-message-to-content {:message-type GET_CUSTOM_ICON
                                                :db-key db-key
                                                :custom-icon-uuid custom-icon-uuid}))

(defn- send-passkey-create-action [message]
  (iframe-content-conn/send-message-to-content
   (assoc message :passkey-request-id (:request-id @(subscribe [:iframe-passkey-create-data])))))

(defn send-passkey-create-confirmed [selection]
  (send-passkey-create-action (assoc selection :message-type PASSKEY_CREATE_CONFIRMED)))

(defn send-passkey-create-cancelled []
  (send-passkey-create-action {:message-type PASSKEY_CREATE_CANCELLED}))

(defn use-browser-passkey [request-id]
  (iframe-content-conn/send-message-to-content {:message-type PASSKEY_USE_BROWSER
                                                :passkey-request-id request-id}))

(defn close-settings-popup
  "Called from the settings popup iframe to close itself."
  []
  (iframe-content-conn/send-message-to-content {:message-type CLOSE_SETTINGS_POPUP}))

(defn send-show-settings-popup
  "Called from the main popup footer gear icon to open the settings popup."
  []
  (iframe-content-conn/send-message-to-content {:message-type SHOW_SETTINGS_POPUP}))

(defn send-passkey-db-chosen
  "Called when user picks a database in step 1."
  [db-key]
  (send-passkey-create-action {:message-type PASSKEY_DB_CHOSEN
                                                :db-key       db-key}))

(defn send-passkey-group-chosen
  "Called when user picks (or names) a group in step 2.
   group-uuid is nil when creating a new group."
  [group-uuid new-group-name]
  (send-passkey-create-action {:message-type   PASSKEY_GROUP_CHOSEN
                                                :group-uuid     group-uuid
                                                :new-group-name new-group-name}))


;;;;;;;;;;; Messages to background ;;;;;;;;;;;;;;;;;;;;;;

(defn send-bg-start-association []
  (u/okp-println "send-to-bg-start-association is called ... ")
  (js/chrome.runtime.sendMessage  (clj->js {:message-type START_ASSOCIATION})))

(defn send-bg-redetect-fields
  "Called from popup box. A message is sent to the background which in turn sends 
  the redetect message to an appropriate content script belonging to the current tab"
  []
  (js/chrome.runtime.sendMessage  (clj->js {:message-type REDETECT_FIELDS})))

(defn send-bg-reconnect-app []
  (u/okp-println "send-reconnect-app is called ... ")
  (js/chrome.runtime.sendMessage  (clj->js {:message-type RECONNECT_APP})))

;;;;;;;;;;;;;;;;;;;;;;;;;;; re-frame events to store and use the data from content script ;;;;;;;;

(defn popup-action-info
  "Provides the popup action data on receiving message from content"
  []
  (subscribe [:iframe-popup-action-info]))

(defn no-browser-enabled-db []
  (subscribe [:iframe-no-browser-enabled-db]))

(defn background-error []
  (subscribe [:iframe-background-error]))

(defn no-matching-entries []
  (subscribe [:iframe-no-matching-entries]))

(defn no-matching-passkeys []
  (subscribe [:iframe-no-matching-passkeys]))

(defn fields-not-filled []
  (subscribe [:iframe-fields-not-filled]))

(defn no-matching-recent-url []
  (subscribe [:iframe-no-matching-recent-url]))

(defn matched-entries []
  (subscribe [:iframe-matched-entries]))

;; Whenever we receive the popup action message POPUP_ACTION from background -> content -> iframe, we store the connection-state and popup ui shown accordingly
(reg-event-fx
 :iframe-popup-action/message-received
 (fn [{:keys [db]} [_event_id {:keys [connection-state association-id association-rejected
                                      page-host site-disabled matched-disabled-host
                                      matched-include-subdomains]}]]
   #_(u/okp-println "The connection-state is " connection-state " association-id " association-id)
   #_(let [existing-connection-state (get-in db [:connection-state])]
       (okp-println "existing-connection-state is " existing-connection-state))

   {:db  (-> db
             (assoc-in [:iframe :connection-state] connection-state)
             (assoc-in [:iframe :association-id] association-id)
             (assoc-in [:iframe :association-rejected] association-rejected)
             (assoc-in [:iframe :page-host] page-host)
             (assoc-in [:iframe :site-disabled] site-disabled)
             (assoc-in [:iframe :matched-disabled-host] matched-disabled-host)
             (assoc-in [:iframe :matched-include-subdomains] matched-include-subdomains))

    ;; Execute the message handler registered for this message-type CONNECTION_STATE_INFO
    :fx [#_[:dispatch [:iframe/execute-message-handler message-type {}]]]}))

#_(reg-event-fx
   :iframe-no-browser-enabled-db/message-received
   (fn [{:keys [db]} [_event_id {:keys [no-browser-enabled-db
                                        no-matching-recent-url
                                        no-matching-entries
                                        background-error]}]]
     {:db (-> db
              (assoc-in [:iframe :no-browser-enabled-db] no-browser-enabled-db)
              (assoc-in [:iframe :no-matching-entries] no-matching-entries)
              (assoc-in [:iframe :no-matching-recent-url] no-matching-recent-url)
              (assoc-in [:iframe :background-error] background-error))}))

(reg-event-fx
 :iframe-msg-box/message-received
 (fn [{:keys [db]} [_event_id {:keys [no-browser-enabled-db
                                      no-matching-recent-url
                                      no-matching-entries
                                      background-error
                                      no-matching-passkeys
                                      fields-not-filled] :as _messagae-data}]]
   {:db (-> db
            (assoc-in [:iframe :no-browser-enabled-db] no-browser-enabled-db)
            (assoc-in [:iframe :no-matching-entries] no-matching-entries)
            (assoc-in [:iframe :no-matching-recent-url] no-matching-recent-url)
            (assoc-in [:iframe :background-error] background-error)
            (assoc-in [:iframe :no-matching-passkeys] no-matching-passkeys)
            (assoc-in [:iframe :fields-not-filled] fields-not-filled))}))

(reg-event-fx
 :iframe-matched-entries-loaded
 (fn [{:keys [db]} [_event_id {:keys [matched-entries fill-target-origin top-origin selection-id passkey-request-id]}]]
   {:db (-> db
            (assoc-in [:iframe :matched-entries] matched-entries)
            (assoc-in [:iframe :selection-id] selection-id)
            (assoc-in [:iframe :passkey-request-id] passkey-request-id)
            (assoc-in [:iframe :fill-target-origin] fill-target-origin)
            (assoc-in [:iframe :top-origin] top-origin))}))

(reg-sub
 :iframe-passkey-request-id
 (fn [db _]
   (get-in db [:iframe :passkey-request-id])))

(reg-sub
 :iframe-selection-id
 (fn [db _]
   (get-in db [:iframe :selection-id])))

(reg-sub
 :iframe-matched-entries
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :matched-entries]))))

(defn fill-target-origin []
  (subscribe [:iframe-fill-target-origin]))

(defn top-origin []
  (subscribe [:iframe-top-origin]))

(reg-sub
 :iframe-fill-target-origin
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :fill-target-origin]))))

(reg-sub
 :iframe-top-origin
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :top-origin]))))

(reg-sub
 :iframe-no-browser-enabled-db
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :no-browser-enabled-db]))))

(reg-sub
 :iframe-no-matching-entries
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :no-matching-entries]))))

(reg-sub
 :iframe-no-matching-recent-url
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :no-matching-recent-url]))))

(reg-sub
 :iframe-background-error
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :background-error]))))

(reg-sub
 :iframe-no-matching-passkeys
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :no-matching-passkeys]))))

(reg-sub
 :iframe-fields-not-filled
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :fields-not-filled]))))

(reg-sub
 :iframe-popup-action-info
 (fn [db]
   {:connection-state (get-in db [:iframe :connection-state])
    :association-id (get-in db [:iframe :association-id])
    :association-rejected (get-in db [:iframe :association-rejected])}))

(defn popup-db-status
  "The app's answer on whether there is anything to fill on the page: nil until it
   arrives, then \"available\", \"no-db\" or \"no-match\""
  []
  (subscribe [:iframe-popup-db-status]))

(reg-event-fx
 :iframe-popup-db-status/message-received
 (fn [{:keys [db]} [_event_id {:keys [reason]}]]
   {:db (assoc-in db [:iframe :popup-db-status] reason)}))

(reg-sub
 :iframe-popup-db-status
 (fn [db]
   (get-in db [:iframe :popup-db-status])))

(defn site-disable-info
  "Provides the data for the main popup's 'Disable/Enable on this site' section"
  []
  (subscribe [:iframe-site-disable-info]))

(reg-sub
 :iframe-site-disable-info
 (fn [db]
   {:page-host (get-in db [:iframe :page-host])
    :site-disabled (get-in db [:iframe :site-disabled])
    :matched-disabled-host (get-in db [:iframe :matched-disabled-host])
    :matched-include-subdomains (get-in db [:iframe :matched-include-subdomains])}))

(reg-event-fx
 :iframe-passkey-create/message-received
 (fn [{:keys [db]} [_event-id {:keys [passkey-create-data]}]]
   {:db (-> db (assoc-in [:iframe :passkey-create-data] passkey-create-data))}))

(defn passkey-create-data []
  (subscribe [:iframe-passkey-create-data]))

(reg-sub
 :iframe-passkey-create-data
 (fn [db [_event-id]]
   (-> db (get-in [:iframe :passkey-create-data]))))

(reg-event-fx
 :iframe-passkey-groups/message-received
 (fn [{:keys [db]} [_event-id {:keys [passkey-groups]}]]
   {:db (assoc-in db [:iframe :passkey-groups] passkey-groups)}))

(reg-sub
 :iframe-passkey-groups
 (fn [db [_event-id]]
   (get-in db [:iframe :passkey-groups])))

(defn passkey-groups []
  (subscribe [:iframe-passkey-groups]))

(reg-event-fx
 :iframe-passkey-entries/message-received
 (fn [{:keys [db]} [_event-id {:keys [passkey-entries]}]]
   {:db (assoc-in db [:iframe :passkey-entries] passkey-entries)}))

(reg-sub
 :iframe-passkey-entries
 (fn [db [_event-id]]
   (get-in db [:iframe :passkey-entries])))

(defn passkey-entries []
  (subscribe [:iframe-passkey-entries]))

(reg-event-fx
 :iframe-passkey-create/success
 (fn [{:keys [db]} [_event-id]]
   {:db (assoc-in db [:iframe :passkey-create-success] true)}))

(reg-sub
 :iframe-passkey-create-success
 (fn [db [_event-id]]
   (get-in db [:iframe :passkey-create-success])))

(defn passkey-create-success? []
  (subscribe [:iframe-passkey-create-success]))
