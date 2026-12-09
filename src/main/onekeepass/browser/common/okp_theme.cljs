(ns onekeepass.browser.common.okp-theme
  "The mui theme shared by all extension popups, following the OneKeePass desktop
   app's look: its primary and secondary colors, and buttons without elevation,
   ripple or upper-cased labels"
  (:require
   [onekeepass.browser.common.mui-components :as m]))

;; The desktop app's light theme colors
(def primary-main "#1976d2")
(def secondary-main "#9c27b0")

(def theme-options
  "Theme options as a clojure map, so a popup that needs more settings (the
   injected shadow dom ones need their container) can merge into it"
  {:palette {:mode "light"
             :primary {:main primary-main}
             :secondary {:main secondary-main}}
   :components
   {;; MuiButtonBase is the base of all button-like components (Button,
    ;; IconButton, ListItemButton ...), so this turns off the ripple for all
    :MuiButtonBase {:defaultProps {:disableRipple true}}
    ;; The variant is left to each button: text buttons such as the settings
    ;; popup's remove button rely on the mui default
    :MuiButton {:defaultProps {:color "primary"
                               :disableElevation true
                               :size "small"}
                ;; Labels keep their own casing instead of mui's upper case
                :styleOverrides {:root {:textTransform "none"}}}}})

(def ^:private okp-theme (delay (m/create-theme (clj->js theme-options))))

(defn themed
  "Renders 'component' (a reagent component vector) inside the shared theme"
  [component]
  [m/mui-theme-provider {:theme @okp-theme}
   component])
