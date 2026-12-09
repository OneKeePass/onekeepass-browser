(ns onekeepass.browser.content.iframe.passkey-create-popup
  "Iframe popup for passkey creation — 5-step state machine.

   Step 1 (:db-pick)    — user picks a database
   Step 2 (:group-pick) — user picks an existing group or types a new group name
   Step 3 (:entry-pick) — user picks an existing entry or types a new entry name
   Step 4 (:saving)     — spinner while backend saves
   Step 5 (:success)    — 'Passkey saved!' then auto-close after 1.5 s"
  (:require
   [applied-science.js-interop :as j]
   [onekeepass.browser.common.utils :as u]
   [onekeepass.browser.common.message-type-names :refer [RESIZE_IFRAME_PASSKEY_CREATE]]
   [onekeepass.browser.common.okp-theme :as okp-theme]
   [onekeepass.browser.common.mui-components
    :refer [mui-box mui-button mui-divider mui-list mui-list-item-button
            mui-list-item-text mui-stack mui-typography]]
   [onekeepass.browser.content.iframe.events.iframe-content-messaging :as iframe-content-messaging]
   [reagent.core :as r]
   [reagent.dom :as rd]))

;; ── local state ───────────────────────────────────────────────────────────────

(def ^:private current-step        (r/atom :db-pick))
(def ^:private prev-step           (r/atom :db-pick))  ;; step to return to when "Go Back" clicked
(def ^:private selected-db-key     (r/atom nil))
(def ^:private selected-group-uuid (r/atom nil))
(def ^:private new-group?          (r/atom false))
(def ^:private new-group-name      (r/atom ""))
(def ^:private selected-entry-uuid (r/atom nil))
(def ^:private new-entry?          (r/atom false))
(def ^:private new-entry-name      (r/atom ""))

;; ── shared helpers ────────────────────────────────────────────────────────────

(def ^:private item-sx
  {:border-radius 1 :mb 0.5
   "&.Mui-selected" {:bgcolor "rgba(25,118,210,0.12)"}})

;; A list gets its own bordered, scrolling box so it stands apart from the
;; headings above it and the buttons below it
(def ^:private list-box-sx
  {:width "100%" :bgcolor "background.paper"
   ;; Width, style and color are set apart: with the "1px solid" shorthand the
   ;; border took the text color instead of the theme's divider color
   :border-width "1px" :border-style "solid" :border-color "divider" :border-radius 1
   :px 0.5 :py 0.5 :max-height 180 :overflow-y "auto"})

(defn- step-title [title]
  [mui-stack {:sx {:text-align "center" :align-items "center"}}
   [mui-typography {:variant "subtitle1" :sx {:font-weight "bold"}} title]])

(defn- section-label [label]
  [mui-typography {:variant "body2" :sx {:font-weight "bold"}} label])

(defn- cancel-button []
  [mui-button {:variant "outlined" :color "inherit"
               :on-click (fn []
                           (reset! prev-step @current-step)
                           (reset! current-step :confirm-cancel))}
   (u/lstr "cancel")])

(defn- use-browser-passkey-button [request-id]
  [mui-button {:variant "outlined"
               :on-click (fn [event]
                           (when (j/get-in event [:nativeEvent :isTrusted])
                             (iframe-content-messaging/use-browser-passkey request-id)))}
   (u/lstr "useBrowserPasskey")])

(defn- action-row
  "The step's buttons below a divider: 'Use browser passkey' on the left when
   'request-id' is given (the first step only), the step's own buttons on the right"
  [request-id & buttons]
  [mui-stack {:spacing 1}
   [mui-divider]
   [mui-box {:sx {:display "flex" :flex-wrap "wrap" :align-items "center" :gap 1}}
    (when request-id
      [use-browser-passkey-button request-id])
    [mui-box {:sx {:flex-grow 1}}]
    (into [:<>] buttons)]])

;; The first row of a group or entry list: picks a new one to be created
(defn- new-item-row [label selected? on-click]
  [mui-list-item-button {:selected selected? :on-click on-click :sx item-sx}
   [mui-list-item-text {:primary label
                        :primaryTypographyProps {:color "primary"}}]])

(defn- text-input [placeholder value-atom]
  [:input {:type        "text"
           :placeholder placeholder
           :value       @value-atom
           :on-change   #(reset! value-atom (-> % .-target .-value))
           :auto-focus  true
           :style       {:width "100%" :box-sizing "border-box"
                         :padding "6px 8px" :font-size "14px"
                         :border "1px solid #ccc" :border-radius "4px"}}])

;; ── Step 1: DB picker ─────────────────────────────────────────────────────────

(defn- step-db-pick [{:keys [databases rp-name request-id]}]
  (let [dbs (or databases [])]
    ;; Pre-select a database the first time this step renders: the one active
    ;; (focused) in the OneKeePass desktop app if reported, otherwise the only
    ;; open db. The user can still pick any other open db from the list.
    (when (nil? @selected-db-key)
      (when-let [k (or (some #(when (:active %) (:db-key %)) dbs)
                       (when (= 1 (count dbs)) (:db-key (first dbs))))]
        (reset! selected-db-key k)))
    [mui-stack {:spacing 1}
     [step-title (u/lstr "passkeySave")]
     (when rp-name
       [mui-typography {:variant "body2" :color "text.secondary" :sx {:text-align "center"}}
        (u/lstr "passkeySite" [rp-name])])
     [mui-divider]
     [section-label (u/lstr "passkeySelectDatabase")]
     [mui-list {:dense true :sx list-box-sx}
      (doall
       (for [{:keys [db-key db-name]} dbs]
         ^{:key db-key}
         [mui-list-item-button
          {:selected (= @selected-db-key db-key)
           :on-click #(reset! selected-db-key db-key)
           :sx       item-sx}
          [mui-list-item-text {:primary db-name}]]))]
     [action-row request-id
      [cancel-button]
      [mui-button {:variant "contained"
                   :disabled (nil? @selected-db-key)
                   :on-click #(iframe-content-messaging/send-passkey-db-chosen @selected-db-key)}
       (u/lstr "next")]]]))

;; ── Step 2: Group picker ──────────────────────────────────────────────────────

(defn- step-group-pick [groups]
  [mui-stack {:spacing 1}
   [step-title (u/lstr "passkeyChooseGroup")]
   [mui-divider]
   [section-label (u/lstr "passkeySelectOrCreateGroup")]
   [mui-list {:dense true :sx list-box-sx}
    [new-item-row (u/lstr "passkeyNewGroup") @new-group?
     (fn []
       (reset! new-group? true)
       (reset! selected-group-uuid nil))]
    (doall
     (for [{:keys [group-uuid name]} (or groups [])]
       ^{:key group-uuid}
       [mui-list-item-button
        {:selected (and (not @new-group?) (= @selected-group-uuid group-uuid))
         :on-click (fn []
                     (reset! new-group? false)
                     (reset! selected-group-uuid group-uuid))
         :sx       item-sx}
        [mui-list-item-text {:primary name}]]))]
   (when @new-group?
     [text-input (u/lstr "passkeyGroupName") new-group-name])
   [action-row nil
    [cancel-button]
    [mui-button {:variant  "contained"
                 :disabled (and (nil? @selected-group-uuid)
                                (not @new-group?))
                 :on-click (fn []
                             (if @new-group?
                               (iframe-content-messaging/send-passkey-group-chosen
                                nil (if (seq @new-group-name) @new-group-name "Passkeys"))
                               (iframe-content-messaging/send-passkey-group-chosen
                                @selected-group-uuid nil)))}
     (u/lstr "next")]]])

;; ── Step 3: Entry picker ──────────────────────────────────────────────────────

(defn- step-entry-pick [entries rp-name]
  (let [entry-list (or entries [])]
    ;; Auto-select "new entry" when group has no entries
    (when (and (empty? entry-list) (not @new-entry?) (nil? @selected-entry-uuid))
      (reset! new-entry? true))
    [mui-stack {:spacing 1}
     [step-title (u/lstr "passkeyChooseEntry")]
     [mui-divider]
     [section-label (u/lstr "passkeySelectOrCreateEntry")]
     [mui-list {:dense true :sx list-box-sx}
      [new-item-row (u/lstr "passkeyNewEntry") @new-entry?
       (fn []
         (reset! new-entry? true)
         (reset! selected-entry-uuid nil))]
      (doall
       (for [{:keys [entry-uuid title]} entry-list]
         ^{:key entry-uuid}
         [mui-list-item-button
          {:selected (and (not @new-entry?) (= @selected-entry-uuid entry-uuid))
           :on-click (fn []
                       (reset! new-entry? false)
                       (reset! selected-entry-uuid entry-uuid))
           :sx       item-sx}
          [mui-list-item-text {:primary title}]]))]
     (when @new-entry?
       [text-input (u/lstr "passkeyEntryName") new-entry-name])
     [action-row nil
      [cancel-button]
      [mui-button {:variant  "contained"
                   :disabled (and (nil? @selected-entry-uuid) (not @new-entry?))
                   :on-click (fn []
                               (reset! current-step :saving)
                               (iframe-content-messaging/send-passkey-create-confirmed
                                {:db-key              @selected-db-key
                                 :group-uuid          (when-not @new-group? @selected-group-uuid)
                                 :new-group-name      (when @new-group?
                                                        (if (seq @new-group-name)
                                                          @new-group-name
                                                          "Passkeys"))
                                 :existing-entry-uuid (when-not @new-entry? @selected-entry-uuid)
                                 :new-entry-name      (when @new-entry?
                                                        (if (seq @new-entry-name)
                                                          @new-entry-name
                                                          (or rp-name "Passkey")))}))}
       (u/lstr "passkeySave")]]]))

;; ── Step 4: Confirm cancel ────────────────────────────────────────────────────

(defn- step-confirm-cancel []
  [mui-stack {:spacing 2 :align-items "center" :sx {:py 2}}
   [mui-typography {:variant "body1" :sx {:font-weight "bold"}} (u/lstr "passkeyCancelCreation")]
   [mui-stack {:direction "row" :spacing 1 :justify-content "center" :sx {:flex-wrap "wrap"}}
    [mui-button {:variant "outlined"
                 :on-click #(reset! current-step @prev-step)}
     (u/lstr "goBack")]
    [mui-button {:variant "contained" :color "error"
                 :on-click #(iframe-content-messaging/send-passkey-create-cancelled)}
     (u/lstr "cancel")]]])

;; ── Step 5: Saving ────────────────────────────────────────────────────────────

(defn- step-saving []
  [mui-stack {:spacing 2 :align-items "center" :sx {:py 4}}
   [mui-typography {:variant "body1" :color "text.secondary"} (u/lstr "passkeySaving")]])

;; ── Step 5: Success ───────────────────────────────────────────────────────────

(defn- step-success []
  [mui-stack {:spacing 1 :align-items "center" :sx {:py 4}}
   [mui-typography {:variant "h5" :color "success.main"} "✓"]
   [mui-typography {:variant "body1"} (u/lstr "passkeySaved")]])

;; ── main content ──────────────────────────────────────────────────────────────

(defn- main-content []
  (let [{:keys [databases rp-name request-id]} @(iframe-content-messaging/passkey-create-data)
        groups   @(iframe-content-messaging/passkey-groups)
        entries  @(iframe-content-messaging/passkey-entries)
        success? @(iframe-content-messaging/passkey-create-success?)]
    ;; Reactive step transitions — guards ensure each fires only once
    (when (and (= @current-step :db-pick) (some? groups))
      (reset! current-step :group-pick))
    (when (and (= @current-step :group-pick) (some? entries))
      (reset! current-step :entry-pick))
    (when (and (not= @current-step :success) success?)
      (reset! current-step :success)
      (js/setTimeout #(iframe-content-messaging/send-passkey-create-cancelled) 1500))
    [mui-box {:sx {:min-height 80
                   :bgcolor    "background.paper"
                   :border-color "black"
                   :border-style "solid"
                   :border-width ".5px"
                   :box-shadow 0
                   :border-radius 1
                   :margin "5px"
                   :padding "8px 10px 8px 10px"}}
     (case @current-step
       :db-pick        [step-db-pick {:databases databases :rp-name rp-name :request-id request-id}]
       ;; 'Use browser passkey' is offered only before the user starts choosing
       ;; where to save the passkey
       :group-pick     [step-group-pick groups]
       :entry-pick     [step-entry-pick entries rp-name]
       :confirm-cancel [step-confirm-cancel]
       :saving         [step-saving]
       :success        [step-success])]))


;; ── auto-resize ───────────────────────────────────────────────────────────────

(defn- send-size-to-host []
  (let [body   (.-body js/document)
        width  (.-scrollWidth body)
        height (.-scrollHeight body)]
    (js/window.parent.postMessage
     #js {:type   RESIZE_IFRAME_PASSKEY_CREATE
          :width  width
          :height height}
     "*")))

(defn- init-auto-resize []
  (let [observer (js/ResizeObserver. (fn [_] (send-size-to-host)))]
    (.observe observer (.-body js/document))
    (send-size-to-host)))

;; ── entry point ───────────────────────────────────────────────────────────────

(defn init []
  (iframe-content-messaging/init-content-connection)
  (init-auto-resize)
  (rd/render [okp-theme/themed [main-content]] (.getElementById ^js/Window js/document "app")))
