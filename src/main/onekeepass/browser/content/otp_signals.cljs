(ns onekeepass.browser.content.otp-signals
  "Tells whether an input is a 2FA code field. Pure checks on input elements, so
   both login detection (which must never take a code field as a username field)
   and code field detection can use them"
  (:require
   [applied-science.js-interop :as j]
   [clojure.string :as str]
   [onekeepass.browser.content.common-ui :as common-ui]))

;; Code fields are text-like. type=password is left out: a password field is
;; handled by login detection
(def ^:private code-input-types #{"text" "tel" "number"})

;; Words that name a 2FA code on their own. Matched at the start of a word, so
;; "user_otp" and "otpCode" match while "hotpink" does not
(def ^:private strong-code-word-re #"(^|[^a-z])(otp|totp|2fa|mfa|one[-_ ]?time|two[-_ ]?factor)")

;; Phrases that name a code only when the field also looks numeric
(def ^:private code-phrase-re
  #"(verification|authentication|security|auth)[-_ ]?code|passcode")

;; Numeric fields that carry these words are card, postal or promotion fields, not
;; a 2FA code (a card's 'security code' is its CVV)
(def ^:private not-a-code-re #"cvv|cvc|csc|card|postal|zip|promo|coupon|gift")

(defn- attr [input attr-name]
  (or (j/call input :getAttribute attr-name) ""))

(defn- label-text
  "The text of the <label for=id> of the input. A page id that is not a valid
   selector must not stop detection"
  [input]
  (try
    (or (common-ui/input-label-text input) "")
    (catch :default _ "")))

(defn- descriptive-text
  "Lower-cased name, id, placeholder, aria-label, autocomplete and label text"
  [input]
  (str/lower-case
   (str/join " | " [(j/get input :name) (j/get input :id)
                    (attr input "placeholder") (attr input "aria-label")
                    (attr input "autocomplete") (label-text input)])))

(defn- max-length
  "The input's maxlength, or nil when it has none (the DOM reports -1)"
  [input]
  (let [n (j/get input :maxLength)]
    (when (and (number? n) (pos? n)) n)))

(defn- numeric-looking? [input]
  (let [mode (str/lower-case (attr input "inputmode"))
        pattern (attr input "pattern")
        n (max-length input)]
    (boolean
     (or (contains? #{"numeric" "decimal"} mode)
         (contains? #{"tel" "number"} (j/get input :type))
         (and n (<= 4 n 8))
         (re-find #"\\d|\[0-9\]" pattern)))))

(defn- code-type? [input]
  (contains? code-input-types (j/get input :type)))

(defn input-visible? [input]
  (j/call input :checkVisibility #js {:visibilityProperty true
                                      :opacityProperty true}))

(defn code-input?
  "True when the input is a single 2FA code field: autocomplete=one-time-code, or a
   2FA word in its name or id, or a code phrase on a numeric-looking field"
  [input]
  (boolean
   (when (code-type? input)
     (let [text (descriptive-text input)
           name-id (str/lower-case (str (j/get input :name) " " (j/get input :id)))
           n (max-length input)]
       (and (not (re-find not-a-code-re text))
            ;; Phone numbers and other long values are not a code
            (or (nil? n) (<= n 10))
            (or (str/includes? (attr input "autocomplete") "one-time-code")
                (re-find strong-code-word-re name-id)
                (and (or (re-find strong-code-word-re text) (re-find code-phrase-re text))
                     (numeric-looking? input))))))))

(defn split-box-input?
  "True for a one character box, as used by code fields split into one box per digit"
  [input]
  (and (code-type? input)
       (= 1 (max-length input))
       (not (re-find not-a-code-re (descriptive-text input)))))

(defn find-split-boxes
  "Finds a code field split into 4 to 8 one character boxes that sit together in one
   container. The arg 'inputs' are visible inputs in document order. Returns the boxes
   as a vec in document order or nil.
   Boxes are grouped by their parent element; when each box has its own wrapper the
   grandparent is used instead. Boxes of one container are next to each other in
   document order, so consecutive runs are grouped (partition-by compares the
   containers by identity and does not hash page elements)"
  [inputs]
  (let [boxes (filterv split-box-input? inputs)
        group-of (fn [container-fn]
                   (->> boxes
                        (partition-by container-fn)
                        (filter #(<= 4 (count %) 8))
                        first))]
    (when (>= (count boxes) 4)
      (some-> (or (group-of #(j/get % :parentElement))
                  (group-of #(j/get-in % [:parentElement :parentElement])))
              vec))))
