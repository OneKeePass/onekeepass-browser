(ns onekeepass.browser.background.events.content
  "All events that handle content script specific ones are implemented here"
  (:require
   [onekeepass.browser.background.events.common :as cmn-event]
   [onekeepass.browser.common.frame-security :as frame-security]
   [onekeepass.browser.common.message-type-names :refer [CONTENT_FRAME_ID
                                                         ENTRY_LIST_STATUS
                                                         NO_BROWSER_ENABLED_DB
                                                         NO_MATCHING_ENTRIES
                                                         POPUP_DB_STATUS
                                                         SELECTED_ENTRY_DETAIL
                                                         SELECTED_ENTRY_OTP
                                                         SHOW_ENTRY_LIST]]
   #_[onekeepass.browser.common.utils :as u]
   [re-frame.core :refer [reg-event-fx]]))

;; Frame ID 0 is top-level browsing context, not in a nested <iframe>. 
;; A positive value indicates that navigation happens in a nested iframe.
;; Frame IDs are unique for a given tab and process

;; Called when a content script from each frame of a tab page sends a loading message 
(reg-event-fx
 :content/loading-initiated
 (fn [{:keys [db]} [_event_id {:keys [tab-id frame-id _tab-url]}]]
   ;; Not sure when :current-tab-id will be nil before this event
   (if (nil? tab-id) {}
       {:db (if (nil? (cmn-event/current-tab-id db)) (assoc db :current-tab-id tab-id) db)
        ;; Here the background sends back to content this message
        :fx [[:common/send-content-message-regfx {:tab-id tab-id
                                                  :frame-id frame-id
                                                  :message-data {:message-type CONTENT_FRAME_ID :frame-id frame-id}}]]})))

;; Called when the tab page identifies the login fields
;; We store the frame-id of content script which located the login fields
;; Typically the frame id is 0
;; Verify: Will the frameid will be any other positive number instead of 0?
(reg-event-fx
 :content/login-fields-identified
 (fn [{:keys [db]} [_event_id {:keys [tab-id frame-id _tab-url]}]]
   ;;    (println "content/login-fields-identified tab-id frame-id _tab-url " tab-id frame-id _tab-url)
   ;;    (println "content/login-fields-identified tab-info "  (get-in db [:tabs tab-id]))
   {:db (-> db (assoc-in [:tabs tab-id :login-field-frame] frame-id))}))


;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn last-filled-first
  "Moves the entry last filled on the tab (a map with keys [db-key entry-uuid]) to the
   top of the list: its database first, the entry first within it. Unchanged when
   the entry is not in the list"
  [matched-entries {:keys [db-key entry-uuid] :as last-filled}]
  (let [in-db? (fn [{:keys [entry-summaries] :as db-entries}]
                 (and (= db-key (:db-key db-entries))
                      (some #(= entry-uuid (:uuid %)) entry-summaries)))]
    (if (or (nil? last-filled) (not-any? in-db? matched-entries))
      matched-entries
      (let [front-entry (fn [{:keys [entry-summaries] :as db-entries}]
                          (let [[hit others] ((juxt filter remove) #(= entry-uuid (:uuid %)) entry-summaries)]
                            (assoc db-entries :entry-summaries (vec (concat hit others)))))
            [hit-dbs other-dbs] ((juxt filter remove) in-db? matched-entries)]
        (vec (concat (map front-entry hit-dbs) other-dbs))))))

(reg-event-fx
 :content/entry-list-loaded
 (fn [{:keys [db]} [_event_id {:keys [browser-enabled-db-available matched-entries url]} request-id]]
   (let [req (get-in db [:reques-ids request-id])
         otp-list? (= (:list-kind req) :otp)
         ;; The "no database" and "no matching entries" messages show only when the
         ;; user clicked the okp icon. A list asked for on focus or typing stays
         ;; silent: pages often focus their login field themselves on load, and a
         ;; code field may be on any page with a code box (SMS, email)
         quiet? (not (:user-initiated req))
         matched-entries (if otp-list?
                           (last-filled-first matched-entries (get-in db [:tabs (:tab-id req) :last-filled-entry]))
                           matched-entries)
         some-matched-entries (some (fn [{:keys [entry-summaries]}] (not-empty entry-summaries)) matched-entries)
         list-status (cond
                       (= browser-enabled-db-available false) "no-db"
                       (empty? some-matched-entries) "no-match"
                       :else "available")
         status-message {:message-type ENTRY_LIST_STATUS :reason list-status}
         ;; When the login fields are inside a nested iframe (frame-id is a positive
         ;; value), rendering the entry list popup in that frame gets clipped by the
         ;; small cross-origin iframe (e.g Charles schwab). In that case we render the
         ;; popup in the main frame (frame 0) at a fixed position instead.
         in-sub-frame? (let [fid (:frame-id req)]
                         (and fid (not (zero? fid))))
         ;; The fill-target-origin is the origin of the frame the credential will be
         ;; typed into (the login-field frame); top-origin is the top page. Equal
         ;; for top-frame logins, different for cross-origin sub-frame logins. Shown
         ;; in the popup so the user can notice when a login is embedded.
         fill-target-origin (cmn-event/url->origin (:frame-url req))
         top-origin (cmn-event/url->origin (:tab-url req))
         selection (when (and req (frame-security/web-origin (:frame-url req)))
                     (assoc req
                            :selection-id request-id
                            :popup-frame-id (if in-sub-frame? 0 (:frame-id req))
                            :entry-ids (frame-security/offered-entry-ids matched-entries)))
         ;; A status request leaves any open list's selection alone
         status-only-db db
         db (if req
              (update-in db [:tabs (:tab-id req)] dissoc :autofill-selection)
              db)]
     #_(u/okp-println "Matched entries" some-matched-entries)
     #_(u/okp-println "empty some-matched-entries val is " (empty? some-matched-entries) "request-id" request-id)
     (cond
       ;; Asked when the toolbar popup opened: the popup shows the status
       (:popup-status req)
       {:db status-only-db
        :fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type POPUP_DB_STATUS :reason list-status} request-id true]]]}

       ;; The page focused the login field itself: no list, only the icon's status
       ;; goes to the frame of the field
       (:status-only req)
       {:db status-only-db
        :fx [[:dispatch [:common/send-tab-message-for-request-id status-message request-id false]]]}

       ;; Nothing to list for an automatic request: no message popup. A login
       ;; field's icon shows why instead; a code field has no icon
       (and quiet? (not= list-status "available"))
       (if otp-list?
         {:db (update db :reques-ids dissoc request-id)}
         {:db db
          :fx [[:dispatch [:common/send-tab-message-for-request-id status-message request-id false]]]})

       (= browser-enabled-db-available false)
       ;; Last argument ensures that the msg popup is shown in main frame
       {:db db :fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type NO_BROWSER_ENABLED_DB} request-id true]]]}

       (empty? some-matched-entries)
       ;; Last argument ensures that the msg popup is shown in main frame
       {:db db :fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type NO_MATCHING_ENTRIES :url url} request-id true]]]}
       (nil? selection)
       {}

       :else
       ;; When login is in a sub-frame, route to the main frame (last arg true) and
       ;; flag the popup to use a fixed position since there is no focused input there
       {:db (assoc-in db [:tabs (:tab-id req) :autofill-selection] selection)
        :fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type SHOW_ENTRY_LIST
                          :matched-entries matched-entries
                          :selection-id request-id
                          :fixed-position in-sub-frame?
                          :fill-target-origin fill-target-origin
                          :top-origin top-origin} request-id in-sub-frame?]]]}))))

(reg-event-fx
 :content/basic-entry-info-loaded
 (fn [{:keys [db]} [_event_id {:keys [message-content request-id]}]]
   (let [{:keys [tab-id db-key entry-uuid list-kind]} (get-in db [:reques-ids request-id])]
     (if (= list-kind :otp)
       ;; Only the code goes to the page; ttl and period are not needed for a fill
       {:fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type SELECTED_ENTRY_OTP
                          :otp-code {:token (:token message-content)}} request-id]]]}
       ;; The entry used to sign in is remembered for this tab (memory only, gone
       ;; when the tab closes) so it is offered first on the 2FA page that follows
       {:db (cond-> db
              (and tab-id db-key entry-uuid)
              (assoc-in [:tabs tab-id :last-filled-entry] {:db-key db-key :entry-uuid entry-uuid}))
        :fx [[:dispatch [:common/send-tab-message-for-request-id
                         {:message-type SELECTED_ENTRY_DETAIL
                          :basic-entry-info message-content} request-id]]]}))))

;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;;

;; Fires when the active tab in a window changes
;; The current-tab-id is set accordingly
(reg-event-fx
 :content/tab-activated
 (fn [{:keys [db]} [_event_id tab-id]]
   {:db (assoc db :current-tab-id tab-id)}))

(reg-event-fx
 :content/tab-removed
 (fn [{:keys [db]} [_event_id tab-id]]
   (let [tabs  (get-in db [:tabs])
         tabs (dissoc tabs tab-id)]
     #_(println "All tab ids are AFTER removal " (keys tabs))
     {:db (assoc db :tabs tabs)})))

;; Here we initialize the tab-url
;; We consider only the frmae id 0 which is for top-level browsing context frame and ignore all other 
;; frame ids
;; It is expected that this event will be called before  :content/loading-initiated
(reg-event-fx
 :content/web-navigation-committed
 (fn [{:keys [db]} [_event_id tab-id frame-id url]]
   (let [selection (get-in db [:tabs tab-id :autofill-selection])
         db (if (or (zero? frame-id) (= frame-id (:frame-id selection)))
              (update-in db [:tabs tab-id] dissoc :autofill-selection)
              db)
         db (update db :reques-ids
                    (fn [requests]
                      (into {} (remove (fn [[_ target]]
                                         (and (= tab-id (:tab-id target))
                                              (or (zero? frame-id)
                                                  (= frame-id (:frame-id target))))))
                            requests)))]
     ;; The last filled entry survives navigation: the 2FA page usually loads after
     ;; the sign in page submits
     {:db (if (zero? frame-id)
            (assoc-in db [:tabs tab-id] {:tab-url url
                                         :login-field-frame nil
                                         :last-filled-entry (get-in db [:tabs tab-id :last-filled-entry])})
            db)})))

#_(reg-event-fx
   :content/tab-updated
   (fn [{:keys [db]} [_event_id tab-id url status]]
     (println "In :content/tab-updated tab-id url status" tab-id url status)
     (if (and (not (nil? url)) (= status "complete"))
       {:fx [[:dispatch [:content/tab-removed tab-id]]]}
       {})))
