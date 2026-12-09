(ns onekeepass.browser.content.inject.input-icon-lifecycle)

(defn track-input-icon!
  "Keep an icon tied to its live input, and retire it when the input disappears.
   The icon is placed again whenever the page layout may have moved the input:
   scroll, window resize, dom changes, a size change of the input or the page,
   css transitions and animations (floating labels, expanding login cards) and
   late loading web fonts. A page often settles only after its login field was
   focused, so the first placement alone can leave the icon off the field.
   Placing is done at most once per animation frame. Returns a cleanup function
   for replacing the icon. No polling is needed."
  [input host on-move on-stale]
  (let [document (.-ownerDocument input)
        window (.-defaultView document)
        active? (atom true)
        observer (atom nil)
        resize-observer (atom nil)
        frame-requested? (atom false)]
    (letfn [(stop! []
              (when (compare-and-set! active? true false)
                (.disconnect @observer)
                (some-> @resize-observer .disconnect)
                (.removeEventListener window "resize" schedule-move!)
                (doseq [event-name ["scroll" "transitionend" "animationend"]]
                  (.removeEventListener window event-name schedule-move! true))))
            (validate! []
              (when @active?
                (if (and (.-isConnected input)
                         (.-isConnected host)
                         (.checkVisibility input #js {:visibilityProperty true
                                                      :opacityProperty true}))
                  true
                  (do (stop!) (on-stale) false))))
            (move! []
              (reset! frame-requested? false)
              (when (validate!)
                (on-move)))
            ;; A field that left the page or was hidden retires its icon at once;
            ;; only the placement waits for the next frame
            (schedule-move! [_]
              (when (and (validate!) (compare-and-set! frame-requested? false true))
                (.requestAnimationFrame window move!)))]
      ;; Our own icon host is a child of body, so adding or styling it also lands
      ;; here; the frame guard keeps that to one extra placement
      (reset! observer (js/MutationObserver. (fn [_ _] (schedule-move! nil))))
      (let [options #js {:childList true :subtree true :attributes true
                         :attributeFilter #js ["class" "style" "hidden"]}]
        (.observe @observer (.-documentElement document) options)
        ;; Document observers do not cross shadow boundaries. Watch each root
        ;; containing the field too, including nested shadow hosts.
        (loop [root (.getRootNode input)]
          (when-let [shadow-host (.-host root)]
            (.observe @observer root options)
            (recur (.getRootNode shadow-host)))))
      ;; A field that grows, or content above it that changes height, moves the
      ;; field without any dom change
      (when-let [ResizeObserver (.-ResizeObserver window)]
        (reset! resize-observer (ResizeObserver. (fn [_ _] (schedule-move! nil))))
        (.observe @resize-observer input)
        (when-let [body (.-body document)]
          (.observe @resize-observer body)))
      (.addEventListener window "resize" schedule-move!)
      ;; Capture also receives scrolling inside nested page containers, and the end
      ;; of transitions and animations on any page element
      (doseq [event-name ["scroll" "transitionend" "animationend"]]
        (.addEventListener window event-name schedule-move! true))
      (some-> (.-fonts document) .-ready (.then #(schedule-move! nil)))
      stop!)))
