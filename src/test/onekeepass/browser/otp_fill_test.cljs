(ns onekeepass.browser.otp-fill-test
  (:require
   [cljs.test :refer-macros [deftest is testing use-fixtures]]
   [onekeepass.browser.background.events.content :as bg-content]
   [onekeepass.browser.background.events.messaging]
   [onekeepass.browser.common.app-version :as app-version]
   [onekeepass.browser.common.message-type-names :refer [ENTRY_LIST_STATUS
                                                         POPUP_DB_STATUS
                                                         SELECTED_ENTRY_DETAIL
                                                         SELECTED_ENTRY_OTP]]
   [onekeepass.browser.content.events.messaging :as content-messaging]
   [onekeepass.browser.content.otp-signals :as otp-signals]
   [re-frame.core :as rf]
   [re-frame.db :as rf-db]))

(use-fixtures :each
  (fn [f]
    (let [restore (rf/make-restore-fn)]
      (try (f) (finally (restore))))))

(defn- capture-dispatches [db event]
  (let [dispatched (atom [])]
    (reset! rf-db/app-db db)
    (rf/clear-fx :dispatch)
    (rf/reg-fx :dispatch #(swap! dispatched conj %))
    (rf/dispatch-sync event)
    {:db @rf-db/app-db :dispatched @dispatched}))

(def ^:private sender
  {:tab-id 4 :frame-id 0
   :tab-url "https://login.example.test/"
   :frame-url "https://login.example.test/"})

(def ^:private supported-app
  {:app-port #js {} :association-id "association" :app-version "0.28.0"})

;;;;;;;;;;;;;;;;;;;;;;;;;; App version gate ;;;;;;;;;;;;;;;;;;;;;;;;;;

(deftest app-version-comparison
  (is (app-version/version-at-least? "0.28.0" "0.28.0"))
  (is (app-version/version-at-least? "0.28.1" "0.28.0"))
  (is (app-version/version-at-least? "1.28.0" "0.28.0"))
  (is (app-version/version-at-least? "0.28" "0.28.0"))
  (is (app-version/version-at-least? "0.28.0-beta.1" "0.28.0"))
  (is (not (app-version/version-at-least? "0.27.9" "0.28.0")))
  (is (not (app-version/version-at-least? "0.9.0" "0.28.0")) "Parts compare as numbers, not text")
  (is (not (app-version/version-at-least? nil "0.28.0")))
  (is (not (app-version/version-at-least? "dev" "0.28.0"))))

(deftest code-list-is-not-asked-of-an-older-app
  (let [{:keys [dispatched]}
        (capture-dispatches (assoc supported-app :app-version "0.27.0")
                            [:get-entry-list (assoc sender :list-kind :otp)])]
    (is (empty? dispatched)))
  (testing "the login list is asked of an older app as before"
    (let [{:keys [dispatched]}
          (capture-dispatches (assoc supported-app :app-version "0.27.0")
                              [:get-entry-list (assoc sender :list-kind :login)])
          request (second (first dispatched))]
      (is (= "EnabledDatabaseMatchedEntryList" (:action request)))
      (is (not (contains? request :list-kind))))))

(deftest code-list-request-carries-the-list-kind
  (let [{:keys [db dispatched]}
        (capture-dispatches supported-app
                            [:get-entry-list (assoc sender :list-kind :otp :user-initiated false)])
        request (second (first dispatched))
        stored (get-in db [:reques-ids (:request-id request)])]
    (is (= "otp" (:list-kind request)))
    (is (= :otp (:list-kind stored)))
    (is (false? (:user-initiated stored)))))

(deftest code-selection-asks-for-a-code-fill
  (let [selection {:selection-id "selection-1" :tab-id 4 :frame-id 0 :popup-frame-id 0
                   :frame-url "https://login.example.test/" :tab-url "https://login.example.test/"
                   :document-id "document-1" :entry-ids #{["vault" "entry-1"]}
                   :list-kind :otp}
        {:keys [db dispatched]}
        (capture-dispatches {:tabs {4 {:autofill-selection selection}}}
                            [:load-selected-entry-detail sender
                             {:db-key "vault" :entry-uuid "entry-1" :selection-id "selection-1"}])
        request (second (first dispatched))]
    (is (= "SelectedEntry" (:action request)))
    (is (= "otp" (:fill-kind request)))
    (is (= :otp (get-in db [:reques-ids (:request-id request) :list-kind])))))

;;;;;;;;;;;;;;;;;;;;;;;;;; Replies ;;;;;;;;;;;;;;;;;;;;;;;;;;

(def ^:private fill-target
  {:tab-id 4 :frame-id 0 :frame-url "https://login.example.test/"
   :document-id "document-1" :db-key "vault" :entry-uuid "entry-1"})

(deftest login-fill-is-remembered-for-the-tab
  (let [{:keys [db dispatched]}
        (capture-dispatches {:reques-ids {"fill" (assoc fill-target :list-kind :login)}}
                            [:content/basic-entry-info-loaded
                             {:message-content {:username "u" :password "p"} :request-id "fill"}])]
    (is (= {:db-key "vault" :entry-uuid "entry-1"} (get-in db [:tabs 4 :last-filled-entry])))
    (is (= SELECTED_ENTRY_DETAIL (:message-type (second (first dispatched)))))))

(deftest code-reply-sends-only-the-code
  (let [{:keys [db dispatched]}
        (capture-dispatches {:reques-ids {"fill" (assoc fill-target :list-kind :otp)}}
                            [:content/basic-entry-info-loaded
                             {:message-content {:token "123456" :ttl 12 :period 30} :request-id "fill"}])
        message (second (first dispatched))]
    (is (= SELECTED_ENTRY_OTP (:message-type message)))
    (is (= {:token "123456"} (:otp-code message)))
    (is (nil? (get-in db [:tabs 4 :last-filled-entry])) "A code fill does not change the remembered sign in entry")))

(deftest last-filled-entry-survives-top-level-navigation
  (let [{:keys [db]}
        (capture-dispatches {:tabs {4 {:last-filled-entry {:db-key "vault" :entry-uuid "entry-1"}
                                       :login-field-frame 0}}}
                            [:content/web-navigation-committed 4 0 "https://login.example.test/2fa"])]
    (is (= {:db-key "vault" :entry-uuid "entry-1"} (get-in db [:tabs 4 :last-filled-entry])))
    (is (nil? (get-in db [:tabs 4 :login-field-frame])))))

(deftest last-filled-entry-goes-first
  (let [matched [{:db-key "a" :entry-summaries [{:uuid "1"} {:uuid "2"}]}
                 {:db-key "b" :entry-summaries [{:uuid "3"} {:uuid "4"}]}]]
    (is (= [{:db-key "b" :entry-summaries [{:uuid "4"} {:uuid "3"}]}
            {:db-key "a" :entry-summaries [{:uuid "1"} {:uuid "2"}]}]
           (bg-content/last-filled-first matched {:db-key "b" :entry-uuid "4"})))
    (is (= matched (bg-content/last-filled-first matched {:db-key "a" :entry-uuid "4"}))
        "An entry uuid from another database does not reorder")
    (is (= matched (bg-content/last-filled-first matched nil)))))

(deftest code-list-without-matches-is-quiet-unless-asked
  (let [request {:tab-id 4 :frame-id 0 :frame-url "https://login.example.test/"
                 :tab-url "https://login.example.test/" :list-kind :otp}
        no-match {:browser-enabled-db-available true :matched-entries []}]
    (let [{:keys [db dispatched]}
          (capture-dispatches {:reques-ids {"r" (assoc request :user-initiated false)}}
                              [:content/entry-list-loaded no-match "r"])]
      (is (empty? dispatched))
      (is (empty? (:reques-ids db))))
    (let [{:keys [dispatched]}
          (capture-dispatches {:reques-ids {"r" (assoc request :user-initiated true)}}
                              [:content/entry-list-loaded no-match "r"])]
      (is (= 1 (count dispatched)) "A click on the icon still gets the short message"))))

(deftest login-list-messages-only-when-asked
  (let [request {:tab-id 4 :frame-id 0 :frame-url "https://login.example.test/"
                 :tab-url "https://login.example.test/" :list-kind :login}]
    (doseq [[reply reason] [[{:browser-enabled-db-available true :matched-entries []} "no-match"]
                            [{:browser-enabled-db-available false :matched-entries []} "no-db"]]]
      (let [{:keys [dispatched]}
            (capture-dispatches {:reques-ids {"r" (assoc request :user-initiated false)}}
                                [:content/entry-list-loaded reply "r"])
            [_ message _ main-frame?] (first dispatched)]
        (is (= 1 (count dispatched)))
        (is (= {:message-type ENTRY_LIST_STATUS :reason reason} message)
            "A list asked for on focus shows no message, only the icon's status")
        (is (false? main-frame?) "The status goes to the frame of the field"))
      (let [{:keys [dispatched]}
            (capture-dispatches {:reques-ids {"r" (assoc request :user-initiated true)}}
                                [:content/entry-list-loaded reply "r"])]
        (is (= 1 (count dispatched)))
        (is (not= ENTRY_LIST_STATUS (:message-type (second (first dispatched))))
            "An icon click still gets the message")))))

(deftest status-only-request-never-opens-the-list
  (let [request {:tab-id 4 :frame-id 0 :frame-url "https://login.example.test/"
                 :tab-url "https://login.example.test/" :list-kind :login
                 :user-initiated false :status-only true}
        open-selection {:selection-id "open-list"}
        {:keys [db dispatched]}
        (capture-dispatches {:reques-ids {"r" request}
                             :tabs {4 {:autofill-selection open-selection}}}
                            [:content/entry-list-loaded
                             {:browser-enabled-db-available true
                              :matched-entries [{:db-key "a" :entry-summaries [{:uuid "1"}]}]} "r"])]
    (is (= [{:message-type ENTRY_LIST_STATUS :reason "available"}] (map second dispatched)))
    (is (= open-selection (get-in db [:tabs 4 :autofill-selection]))
        "A selection of a list that is open stays usable")))

(deftest toolbar-popup-gets-the-db-status
  (doseq [[reply reason] [[{:browser-enabled-db-available false :matched-entries []} "no-db"]
                          [{:browser-enabled-db-available true :matched-entries []} "no-match"]
                          [{:browser-enabled-db-available true
                            :matched-entries [{:db-key "a" :entry-summaries [{:uuid "1"}]}]} "available"]]]
    (let [request {:tab-id 4 :frame-id 0 :frame-url "https://login.example.test/"
                   :tab-url "https://login.example.test/" :list-kind :login
                   :user-initiated false :status-only true :popup-status true}
          open-selection {:selection-id "open-list"}
          {:keys [db dispatched]}
          (capture-dispatches {:reques-ids {"r" request}
                               :tabs {4 {:autofill-selection open-selection}}}
                              [:content/entry-list-loaded reply "r"])]
      (testing reason
        (is (= [[:common/send-tab-message-for-request-id
                 {:message-type POPUP_DB_STATUS :reason reason} "r" true]]
               dispatched)
            "Only the popup gets the status, in the main frame")
        (is (= open-selection (get-in db [:tabs 4 :autofill-selection])))))))

(deftest code-replies-are-bound-to-the-frame-origin
  (let [old-window (.-window js/globalThis)
        old-chrome (.-chrome js/globalThis)
        listener (atom nil)
        dispatched (atom [])]
    (try
      (set! js/globalThis.window #js {:location #js {:origin "https://different.example.test"}})
      (set! js/globalThis.chrome
            #js {:runtime #js {:onMessage #js {:addListener #(reset! listener %)}}})
      (content-messaging/register-message-listener)
      (with-redefs [rf/dispatch #(swap! dispatched conj %)]
        (@listener #js {:message-type SELECTED_ENTRY_OTP
                        :expected-fill-origin "https://login.example.test"
                        :otp-code #js {:token "123456"}}
                   nil nil)
        (@listener #js {:message-type SELECTED_ENTRY_OTP :otp-code #js {:token "123456"}} nil nil))
      (is (empty? @dispatched))
      (set! js/globalThis.window #js {:location #js {:origin "https://login.example.test"}})
      (with-redefs [rf/dispatch #(swap! dispatched conj %)]
        (@listener #js {:message-type SELECTED_ENTRY_OTP
                        :expected-fill-origin "https://login.example.test"} nil nil))
      (is (= :received-selected-entry-otp (ffirst @dispatched)))
      (finally
        (set! js/globalThis.window old-window)
        (set! js/globalThis.chrome old-chrome)))))

;;;;;;;;;;;;;;;;;;;;;;;;;; Code field detection ;;;;;;;;;;;;;;;;;;;;;;;;;;

(defn- fake-input
  "A stand-in for an input element with the given properties and attributes"
  [{:keys [type name id max-length parent] :or {type "text" name "" id "" max-length -1}} attrs]
  #js {:type type :name name :id id :maxLength max-length :parentElement parent
       :getAttribute (fn [attr-name] (get attrs attr-name))})

(deftest code-field-detection
  (is (otp-signals/code-input? (fake-input {} {"autocomplete" "one-time-code"})))
  (is (otp-signals/code-input? (fake-input {:name "totp"} {})))
  (is (otp-signals/code-input? (fake-input {:id "user_otp"} {})))
  (is (otp-signals/code-input? (fake-input {:type "tel"} {"placeholder" "Verification code"})))
  (is (otp-signals/code-input? (fake-input {:max-length 6} {"aria-label" "Authentication code"})))
  (testing "a code phrase alone is not enough without a numeric-looking field"
    (is (not (otp-signals/code-input? (fake-input {} {"placeholder" "Security code"})))))
  (testing "fields that are not a 2FA code"
    (is (not (otp-signals/code-input? (fake-input {:name "username"} {}))))
    (is (not (otp-signals/code-input? (fake-input {:name "hotpink"} {}))))
    (is (not (otp-signals/code-input? (fake-input {:max-length 4} {"placeholder" "Card security code"}))))
    (is (not (otp-signals/code-input? (fake-input {:type "password" :name "otp"} {}))))
    (is (not (otp-signals/code-input? (fake-input {:name "otp_phone" :max-length 15} {}))))))

(deftest split-box-detection
  (let [container #js {}
        boxes (mapv (fn [_] (fake-input {:max-length 1 :parent container} {})) (range 6))
        other (fake-input {:name "username"} {})]
    (is (= boxes (otp-signals/find-split-boxes (into [other] boxes))))
    (is (nil? (otp-signals/find-split-boxes (subvec boxes 0 3))) "Three boxes are not a code")
    (testing "boxes each wrapped in their own element group by the grandparent"
      (let [row #js {}
            wrapped (mapv (fn [_] (fake-input {:max-length 1 :parent #js {:parentElement row}} {}))
                          (range 6))]
        (is (= wrapped (otp-signals/find-split-boxes wrapped)))))))
