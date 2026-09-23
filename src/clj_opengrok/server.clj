(ns clj-opengrok.server
  "TCP server answering searches.

  A client connects, sends one EDN map of search options, e.g.
  {:dir \"/path/to/project/src\" :def \"main\"}, and reads the same text
  the command line prints until the server closes the connection. :dir is any
  directory inside an indexed project."
  (:require
   [clojure.edn :as edn]
   [clojure.java.io :as io]
   [clojure.tools.logging :as log])
  (:import
   (java.io IOException PushbackReader)
   (java.net InetAddress ServerSocket Socket)))

(def ^:private request-timeout-ms 10000)

(def ^:private request-keys
  [:dir :def :ref :path :hist :text :type :sort :quiet])

(defn- check-request [request]
  (when-not (map? request)
    (throw (ex-info "request must be a map, e.g. {:dir \"/path\" :text \"main\"}" {})))
  (doseq [[k v] request]
    (cond
      (not (some #{k} request-keys))
      (throw (ex-info (str "unknown key " (pr-str k) ", use one of "
                           (pr-str request-keys))
                      {}))

      (and (= k :quiet) (not (boolean? v)))
      (throw (ex-info ":quiet must be true or false" {}))

      (and (not= k :quiet) (not (string? v)))
      (throw (ex-info (str k " must be a string") {}))))
  ;; A relative path would refer to the directory of the server.
  (when-not (re-find #"^(~(/|$)|/|\\|[A-Za-z]:)" (:dir request ""))
    (throw (ex-info ":dir must be an absolute path" {})))
  request)

(defn- read-request [^Socket socket]
  (check-request (edn/read (PushbackReader.
                            (io/reader socket :encoding "UTF-8")))))

(defn- handle [^Socket socket handler]
  (try
    (with-open [socket socket
                out (io/writer socket :encoding "UTF-8")]
      (.setSoTimeout socket request-timeout-ms)
      (binding [*out* out
                *flush-on-newline* false]
        (try
          (handler (read-request socket))
          (catch Throwable e
            (log/warn e "request failed")
            (println (str "\nclj-opengrok error: "
                          (or (ex-message e) (class e))))))))
    (catch IOException e
      (log/debug e "client disconnected"))))

(defn open
  "Binds `port` on the loopback interface only."
  ^ServerSocket [port]
  (ServerSocket. (int port) 50 (InetAddress/getByName "127.0.0.1")))

(defn serve
  "Accepts connections forever, calling `handler` with the options of each
  request while *out* is bound to the client."
  [^ServerSocket server handler]
  (while (not (.isClosed server))
    (let [socket (.accept server)]
      (.start (Thread. ^Runnable #(handle socket handler))))))
