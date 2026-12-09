(ns onekeepass.browser.content.otp-fields
  "2FA code fields: finds the page's code field, opens the list of the site's entries
   that have a TOTP when the field is focused or clicked, and fills the picked
   entry's current code. No okp icon is shown on a code field: on split boxes it
   would sit on the first box only, and the list itself opens from the field"
  (:require
   [applied-science.js-interop :as j]
   [clojure.string :as str]
   [onekeepass.browser.content.common-ui :as common-ui]
   [onekeepass.browser.content.context :as context]
   [onekeepass.browser.content.events.messaging :as messaging-event]
   [onekeepass.browser.content.form-fields :as form-fields]
   [onekeepass.browser.content.iframe.popup-host :as popup-host]
   [onekeepass.browser.content.inject.input-field-okp-icon :as input-field-okp-icon]
   [onekeepass.browser.content.inject.listener-store :as listener-store]
   [onekeepass.browser.content.otp-signals :as otp-signals]))

;; Whether the connected desktop app fills 2FA codes: nil until asked, then the
;; last answer. An app older than the release that added code fill answers a code
;; request with the password list, so nothing is shown on a code field until the
;; background says the app supports it
(def ^:private otp-fill-supported (atom nil))

(defn- when-otp-fill-supported
  "Calls 'f' when the app is known to fill codes; otherwise asks the background
   first. A 'no' is not kept: the app may only now be associating, so the next
   call asks again"
  [f]
  (if (true? @otp-fill-supported)
    (f)
    (messaging-event/send-otp-fill-support-query
     (fn [supported?]
       (reset! otp-fill-supported supported?)
       (when supported?
         (f))))))

(defn- code-blank? []
  (every? #(str/blank? (j/get % :value)) (context/code-inputs)))

(defn- request-code-list
  "Asks for the code entry list for 'input' unless the list is already open under it.
   The request is never treated as user initiated: with no icon to click, a field
   click must not bring up the 'no matching entries' message or the connect dialog
   when the user only wants to type the code. The support answer may arrive after
   the focus moved on; nothing is shown then"
  [input]
  (when-otp-fill-supported
   (fn []
     (when (and (identical? input (common-ui/deep-active-element))
                (not (popup-host/entry-list-popup-open-for? input)))
       (messaging-event/send-get-otp-entry-list false)))))

(defn- handle-focused-code-input
  "On focus the list opens only while the code is still empty"
  [input]
  (when-not (or (input-field-okp-icon/listeners-suppressed?) (not (code-blank?)))
    (request-code-list input)))

(defn- code-focus-listener [evt]
  (j/call evt :stopPropagation)
  ;; A login field's icon is not left showing while the user is on the code field
  (input-field-okp-icon/remove-input-okp-icon!)
  (handle-focused-code-input (j/get evt :target)))

;; A click on a field that already has focus gets no focus event, so the list that
;; was closed (Escape, outside click, a typed code) opens again from here. A click on
;; a field without focus is left to the focus listener, so one click asks once.
;; pointerdown runs before the focus moves, which tells the two apart
(defn- code-pointerdown-listener [evt]
  (let [input (j/get evt :target)]
    (when (and (not (input-field-okp-icon/listeners-suppressed?))
               (identical? input (common-ui/deep-active-element)))
      (request-code-list input))))

;; Typing a code by hand closes the list
(defn- code-input-listener [_evt]
  (when-not (or (input-field-okp-icon/listeners-suppressed?) (code-blank?))
    (messaging-event/hide-entry-list)))

(defn- add-code-input-listeners [inputs]
  (doseq [input inputs]
    (listener-store/add-input-named-event-listener input "focus" code-focus-listener)
    (listener-store/add-input-named-event-listener input "pointerdown" code-pointerdown-listener)
    (listener-store/add-input-named-event-listener input "input" code-input-listener))

  ;; The page often focuses the code field itself on load, before our focus
  ;; listener was there. Otherwise the support question is asked now: when the app
  ;; is connected but not yet associated this starts the association, so the
  ;; field's first focus already gets an answer
  (let [active (common-ui/deep-active-element)]
    (if (and (.hasFocus js/document) (context/code-input? active))
      (handle-focused-code-input active)
      (when-otp-fill-supported (fn [] nil)))))

(defn identify-code-fields
  "Finds the page's 2FA code field: a code split into one box per digit, else the
   first single code field. Runs with login detection, on load and on dom mutation"
  [& _]
  (let [inputs (filterv otp-signals/input-visible? (form-fields/get-all-input-elements js/document))
        target (or (otp-signals/find-split-boxes inputs)
                   (some-> (first (filter otp-signals/code-input? inputs)) vector))]
    (when (and (seq target) (not= target (context/code-inputs)))
      (context/store-code-inputs target)
      (add-code-input-listeners target))))

(defn- fill-split-boxes! [inputs code]
  (doseq [[input ch] (map vector inputs code)]
    (form-fields/fill-one-input! input (str ch))))

(defn fill-code
  "Called with the picked entry's current code (a map with key :token). Fills the
   single code field, or one character per box. Nothing is filled into a field that
   is hidden or covered at fill time, or into boxes that do not match the code's
   length. The code is not kept"
  [{:keys [token]}]
  (let [inputs (context/code-inputs)
        code (when (string? token) (str/trim token))]
    (when (and (seq inputs) code (re-matches #"[0-9A-Za-z]{4,10}" code))
      ;; As in form-fields/fill-inputs: our listeners must not react to the
      ;; programmatic input events
      (input-field-okp-icon/set-suppress-listeners! true)
      (let [filled? (try
                      (cond
                        (= 1 (count inputs))
                        (let [input (first inputs)]
                          (when (form-fields/safe-to-fill? input)
                            (form-fields/fill-one-input! input code)
                            true))

                        (and (= (count inputs) (count code))
                             (every? form-fields/safe-to-fill? inputs))
                        (do (fill-split-boxes! inputs code)
                            true)

                        :else
                        false)
                      (finally
                        (input-field-okp-icon/set-suppress-listeners! false)))]
        (messaging-event/hide-entry-list)
        (when-not filled?
          (messaging-event/show-fields-not-filled-message))))))
