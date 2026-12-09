(ns onekeepass.browser.content.common-ui
  (:require
   [applied-science.js-interop :as j]
   [clojure.string :as str]
   [onekeepass.browser.common.utils :as u]
   [onekeepass.browser.content.constants :refer [PASSWORD]]))

#_(defn contains-val?
    "A sequential search to find a member with an early exit"
    [coll val]
    (reduce #(if (= val %2) (reduced true) %1) false coll))

(set! *warn-on-infer* true)

(def ALLOWED_TYPES ["text", "password", "email"])

(def POSSIBLE_FIELD_NAMES ["user" "username" "login" "email" "email address" "memeber" "membership" "account" "phone number or email"])

(defn- check-possible-username
  "Checks whether the passed string value matches to any one of the standard field names or props 
   that are found for a typical username field"
  [input-string]
  (if (str/blank? input-string)
    false
    (let [lower-input (str/lower-case input-string)]
      (boolean (some #(str/includes? lower-input %) POSSIBLE_FIELD_NAMES)))))

(defn input-label-text
  "Extracts relevant text from an input's label."
  [input-el]
  (let [id (j/get input-el :id)
        label-el (when id (js/document.querySelector (str "label[for='" id "']")))
        label-text (if label-el (j/get label-el :textContent) "")]
    label-text))

(defn is-possible-username-input
  "Determines whether the arg 'input' is a username type field or not based on certain properties of this input field"
  [input]
  (let [[name id placeholder] (j/let [^:js {:keys [name id placeholder]} input]
                                [name id placeholder])

        autocomplete (j/call-in input [:getAttribute] "autocomplete")
        arial-label  (j/call-in input [:getAttribute] "aria-label")
        label (input-label-text input)]

    (boolean (some check-possible-username [name id placeholder autocomplete arial-label label]))))

#_(defn is-input-action-login [input]
    (j/let [^:js {:keys [formAction baseURI]} input]
      (or (.test regex-utils/login-action-combined-regex formAction)
          (.test regex-utils/login-action-combined-regex baseURI))))

;; navigator.userActivation is true for a few seconds after the user clicked, tapped
;; or pressed a key in this page, and false when the page moved focus on its own
;; (autofocus or a .focus() call on load). A browser without it is taken as active,
;; which keeps the behaviour from before this check
(defn user-activated? []
  (if-some [activation (j/get js/navigator :userActivation)]
    (boolean (j/get activation :isActive))
    true))

(defn is-element-hidden-by-css [^js/Element element]
  ;; css is CSSStyleDeclaration obj
  ;; Throws exception if element is not valid 'Element'
  (if (instance? js/Element element)
    (let [css ^js/CSSStyleDeclaration (js/window.getComputedStyle element)

          ;; tag-info (str  "Tag: " (j/get element :tagName)  ",className: " (j/get element :className))

          visibility (j/call css :getPropertyValue "visibility")
          display (j/call css :getPropertyValue "display")

          ;; _ (when (= display "none") (u/okp-console-log "Element style when no dislay" (j/get-in element [:style :display] )))
          
          ;; Sometimes an element may be hidden just making it height 0
          height (j/call css :getPropertyValue "height")
          ;; Parse the height string to a floating-point number
          ;; parseFloat will correctly parse "0px", "0%", "0em" to 0
          height-val (js/parseFloat height)

          ;; hidden (or (= visibility "hidden") (= display "none") (zero? height-val))
          
          ;; In yahoo login page, one of the ancestor had zero height and that resulted hiden value for username
          ;; Adding not block check with zero height worked
          ;; hidden (or (= visibility "hidden") (= display "none")  (and (zero? height-val) (not= display "block")))
          
          hidden (or (= visibility "hidden") (= display "none")  #_(and (zero? height-val) (= display "block")))
          ]

      #_(when hidden
        ;; (u/okp-console-log "Style get is " (j/get element :style ))
        ;; (u/okp-console-log "Display get is " (j/call css :getPropertyValue "display"))
        ;; (u/okp-console-log "dominantBaseline get is " (j/call css :getPropertyValue "dominantBaseline"))
        ;; (u/okp-console-log "MozAnimation get is " (j/call css :getPropertyValue "MozAnimation")) 
        ;; (u/okp-console-log "In is-element-hidden-by-css computed style is" css)
        (u/okp-console-log "In is-element-hidden-by-css" "TagInfo " tag-info ","  "visibility " visibility ", display " display, "height-val" height-val   " final " hidden "element" element))
      hidden)
    false))

(defn is-any-ancestor-hidden [^js/Element element]
  (let [parent (j/get element :parentElement)]
    ;; (u/okp-console-log "In is-any-ancestor-hidden" "element" element "with parent" parent)
    (if (nil? parent) false
        (if (is-element-hidden-by-css parent)
          #_(do
            (u/okp-console-log "Ancestor hidden found" "element" element "with parent" parent)
            true)
          true
          (is-any-ancestor-hidden parent #_(j/get parent :parentElement))))))

(defn is-skipped-input [input]
  (or (.-hidden input)  (.-disabled input) (not (u/contains-val? ALLOWED_TYPES (.-type input)))))

(defn is-hidden-password-input
  [input]
  (and (= (.-type input) PASSWORD) (or (.-hidden input) (.-disabled input))))

;; "password" anywhere, or a short form standing alone between non-letters
;; (pf.pass, user-pwd, passcode) - so 'passport' or 'bypass_count' do not match.
(def ^:private password-hint-regex
  #"password|(^|[^a-z])(pass|passwd|pwd|passcode)($|[^a-z])")

(defn- password-hint? [s]
  (and (string? s) (boolean (re-find password-hint-regex (str/lower-case s)))))

(defn is-disguised-password-input
  "True for a type=text input that is really the password field. Some login pages
   keep the password input as type=text and only switch it to type=password in
   their own focus handler, so autofill does not see a password field
   (e.g apias.vsp.com: id=password, name=pf.pass, onfocus=\"this.type='password'\")."
  [input]
  (and (= (j/get input :type) "text")
       (boolean (some password-hint?
                      [(j/get input :id)
                       (j/get input :name)
                       (j/get input :placeholder)
                       (j/call input :getAttribute "aria-label")
                       (j/call input :getAttribute "autocomplete")
                       (input-label-text input)]))))

(defn is-passord-input [input]
  (or (= (j/get input :type) PASSWORD)
      (is-disguised-password-input input)))

(defn is-hidden-text-input
  [input]
  (and (or (= (.-type input) "text") (= (.-type input) "email")) (or (.-hidden input) (.-disabled input))))

(defn is-hidden-input
  [input]
  (or (.-hidden input) (.-disabled input)))

(defn matches-with-node-name? [el tag]
  (when el (= (str/upper-case tag) (str/upper-case (j/get el :nodeName)))))

(defn input-props-as-map [input]
  {:name (j/get input :name)
   :id (j/get input :id)
   :type (j/get input :type)})

(defn form-props-as-map [form]
  {;; number of controls in the form
   :length (j/get form :length)
   :action (j/get form :action)
   ;; the default method is 'get'
   :method (j/get form :method)
   :name (j/get form :name)})

;; document.activeElement retargets to the outermost shadow host, not the element
;; actually focused inside (possibly nested) shadow DOM. e.g on hbomax the input
;; lives several open shadow roots deep under <gi-login>, so document.activeElement
;; returns <gi-login>, not the <input>. Descend through each shadow root's own
;; activeElement to reach the real focused element. Each level may itself be the
;; host of a nested shadow root, so we loop until there is no deeper active element.
;;
;; Boundaries this intentionally does NOT cross:
;;  - Closed shadow roots: .shadowRoot is nil, so the walk stops at the host. This
;;    is fine - get-all-input-elements cannot enter a closed root either, so such
;;    an input is never detected/stored, and we never reach the anchor step.
;;  - Iframes: a focused field inside an <iframe> makes the top document's
;;    activeElement the <iframe> element. We do not descend into another document;
;;    the input's own frame runs its own content script (all_frames), and
;;    cross-origin sub-frame logins use the fixed-position popup instead.
(defn deep-active-element []
  (loop [^js el js/document.activeElement]
    (let [sr (when el (.-shadowRoot el))
          inner (when sr (.-activeElement sr))]
      (if (and inner (not (identical? inner el)))
        (recur inner)
        el))))
