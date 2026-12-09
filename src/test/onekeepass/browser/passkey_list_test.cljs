(ns onekeepass.browser.passkey-list-test
  (:require
   [cljs.test :refer-macros [deftest is testing]]
   [onekeepass.browser.background.events.passkey :as passkey]))

(deftest passkey-list-shows-the-entry-title-icon-and-db-name
  (let [[{:keys [db-name entry-summaries]}]
        (passkey/passkey-summaries->matched-entries
         [{:entry-uuid "1" :db-key "/dbs/Test34.kdbx" :rp-id "webauthn.io" :username "okp1"
           :title "My login" :icon-id 12 :custom-icon-uuid "icon-1" :db-name "Test34"}
          {:entry-uuid "2" :db-key "/dbs/Test34.kdbx" :rp-id "webauthn.io" :username "okp2"
           :title "" :icon-id 0 :custom-icon-uuid nil :db-name "Test34"}])]
    (is (= "Test34" db-name))
    (is (= [{:uuid "1" :title "My login" :secondary-title "okp1" :icon-id 12 :custom-icon-uuid "icon-1"}
            {:uuid "2" :title "webauthn.io" :secondary-title "okp2" :icon-id 0 :custom-icon-uuid nil}]
           entry-summaries)
        "An entry without a title shows the site"))
  (testing "an older app's reply without these fields looks as before"
    (let [[{:keys [db-name entry-summaries]}]
          (passkey/passkey-summaries->matched-entries
           [{:entry-uuid "1" :db-key "/dbs/Test34.kdbx" :rp-id "webauthn.io" :username "okp1"}])]
      (is (= "Test34.kdbx" db-name))
      (is (= [{:uuid "1" :title "webauthn.io" :secondary-title "okp1" :icon-id 0 :custom-icon-uuid nil}]
             entry-summaries)))))
