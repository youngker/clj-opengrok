(ns clj-opengrok.core
  (:require
   [clj-opengrok.index :as index]
   [clj-opengrok.search :as search]
   [clj-opengrok.server :as server]
   [clojure.string :as string]
   [clojure.tools.cli :refer [parse-opts]])
  (:gen-class))

(def cli-options
  [["-R" "--conf file" "search, project (default: found from current dir)"]
   ["-d" "--def definition" "search, definition"]
   ["-r" "--ref reference" "search, reference"]
   ["-p" "--path path" "search, file"]
   ["-h" "--hist history" "search, history"]
   ["-f" "--text text" "search, text"]
   ["-t" "--type type" "search, type (c/h/java...)"]
   ["-o" "--sort order" "search, date or path :default relevance"]
   ["-q" "--quiet" "search, does not show page."]
   ["-i" "--ignore file-ext" "index, *.o:out (default: common build output)"]
   ["-s" "--src-root path" "index, source root (default: current dir)"]
   [nil "--port port" "server, port on 127.0.0.1"
    :default 7878
    :parse-fn #(Integer/parseInt %)
    :validate [#(< 0 % 65536) "must be between 1 and 65535"]]
   ["-v" "--version"]])

(defn usage [options-summary]
  (string/join
   \newline
   [""
    "Usage: clj-opengrok action options"
    "  clj-opengrok index"
    "  clj-opengrok search -d|r|p|h|f|t text"
    "  clj-opengrok server"
    ""
    "Options:"
    options-summary
    ""
    "Actions:"
    "  index      Creating the index"
    "  search     Searching the text"
    "  server     Answering searches over TCP"
    ""
    "See documentation on https://github.com/youngker/clj-opengrok"]))

(defn error-msg [errors]
  (str "The following errors occurred while parsing your command:\n\n"
       (string/join \newline errors)))

(defn exit [status msg]
  (println msg)
  (System/exit status))

(defn version []
  (let [version (.getImplementationVersion
                 (.getPackage (Class/forName "clj_opengrok.core")))]
    (str "clj-opengrok v" version)))

(defn- serve [port]
  (let [socket (try
                 (server/open port)
                 (catch java.net.BindException e
                   (exit 1 (str "Cannot listen on port " port ": "
                                (ex-message e)))))]
    (println (str "Listening on 127.0.0.1:" port))
    (server/serve socket #(time (search/run %)))))

(defn -main [& args]
  ;; Without an explicit config, drop the JDK default handler to avoid
  ;; printing every log message twice.
  (when-not (System/getProperty "java.util.logging.config.file")
    (.reset (java.util.logging.LogManager/getLogManager)))
  (let [root (java.util.logging.Logger/getLogger "")]
    (.addHandler root (java.util.logging.ConsoleHandler.)))

  (let [{:keys [options arguments errors summary]}
        (parse-opts args cli-options)]
    (cond
      (:version options) (exit 0 (version))
      (not= (count arguments) 1) (exit 1 (usage summary))
      errors (exit 1 (error-msg errors)))
    (try
      (case (first arguments)
        "search" (time (search/search options))
        "index" (time (index/index options))
        "server" (serve (:port options))
        (exit 1 (usage summary)))
      (catch clojure.lang.ExceptionInfo e
        (exit 1 (str "clj-opengrok error: " (ex-message e))))))

  ;; clojure.java.shell/sh uses futures, whose idle threads would otherwise
  ;; keep the JVM alive for about a minute.
  (shutdown-agents))
