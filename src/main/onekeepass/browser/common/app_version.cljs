(ns onekeepass.browser.common.app-version
  (:require
   [clojure.string :as str]))

;; The first desktop app release that answers a 2FA code list and a code fill.
;; An older app ignores the request fields that ask for them and would answer with
;; the password list and the password instead
(def OTP_FILL_MIN_APP_VERSION "0.28.0")

(defn- version-parts
  "The numeric parts of a version like 0.28.0 or 0.28.0-beta.1 as a vec of ints,
   or nil when it does not start with a number"
  [version]
  (when (string? version)
    (let [core (first (str/split version #"[-+]"))
          parts (str/split core #"\.")]
      (when (every? #(re-matches #"\d+" %) parts)
        (mapv #(js/parseInt % 10) parts)))))

(defn version-at-least?
  "True when 'version' is the same as or later than 'minimum'. An unknown or
   unparseable version is never at least the minimum"
  [version minimum]
  (let [a (version-parts version)
        b (version-parts minimum)]
    (boolean
     (when (and a b)
       (let [n (max (count a) (count b))
             pad #(into % (repeat (- n (count %)) 0))]
         (>= (compare (pad a) (pad b)) 0))))))

(defn otp-fill-supported? [app-version]
  (version-at-least? app-version OTP_FILL_MIN_APP_VERSION))
