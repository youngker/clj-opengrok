(ns clj-opengrok.search
  "Searches an index with the SearchEngine of OpenGrok. Classes of Lucene are
  avoided on purpose, they change more often than those of OpenGrok."
  (:require
   [clj-opengrok.conf :as conf]
   [clojure.tools.logging :as log])
  (:import
   (java.io File)
   (java.util ArrayList)
   (org.opengrok.indexer.configuration RuntimeEnvironment)
   (org.opengrok.indexer.search Hit SearchEngine)
   (org.opengrok.indexer.web SortOrder)))

(def ^{:private true}
  ^RuntimeEnvironment env
  (RuntimeEnvironment/getInstance))

(defn- sort-order ^SortOrder [opts]
  (case (:sort opts)
    "date" SortOrder/LASTMODIFIED
    "path" SortOrder/BY_PATH
    SortOrder/RELEVANCY))

(defn- search-engine ^SearchEngine [opts]
  (doto (SearchEngine. Integer/MAX_VALUE)
    (.setDefinition (:def opts))
    (.setSymbol (:ref opts))
    (.setFile (:path opts))
    (.setHistory (:hist opts))
    (.setFreetext (:text opts))
    (.setType (:type opts))
    (.setSortOrder (sort-order opts))))

(defn- check-query [^SearchEngine engine opts]
  (when-not (.isValidQuery engine)
    (throw (ex-info
            (if (some opts [:def :ref :path :hist :text])
              (str "invalid query, quote it or escape special characters "
                   "such as ( [ { : / with a backslash")
              (str "nothing to search for, give a definition, reference, "
                   "path, history or text"))
            {}))))

(defn- show-hit [^Hit hit]
  (let [file (File. (.getSourceRootPath env) (.getPath hit))
        line (str (.getLine hit))
        ;; A match of the path alone has no line number.
        line-num (if (= line "...") "1" (.getLineno hit))]
    (println
     (str (.getAbsolutePath file)
          ":"
          line-num
          ": "
          (subs line 0 (min 200 (count line)))))))

(defn- show-page-info [opts page total-page]
  (when-not (:quiet opts)
    (println (format "clj-opengrok> %s/%s" page total-page))))

(defn- show-results [^SearchEngine engine opts]
  (check-query engine opts)
  (let [total-hits (.search engine)
        page-size (.getHitsPerPage env)
        total-page (max 1 (quot (+ total-hits page-size -1) page-size))]
    (log/infof
     "totalpages : %d hits/page : %d totalhits : %d"
     total-page
     page-size
     total-hits)
    (if (zero? total-hits)
      (do (show-page-info opts 1 total-page)
          (println "\nNo match found."))
      (do (dotimes [page total-page]
            (let [start (* page page-size)
                  hits (ArrayList.)]
              (show-page-info opts (inc page) total-page)
              (.results engine start (min total-hits (+ start page-size)) hits)
              (run! show-hit hits)
              (flush)))
          (println "\nSearching complete.")))))

(def ^{:private true
       :doc "Path and timestamp of the configuration held by `env`."}
  loaded-configuration
  (atom nil))

(defn- ensure-configuration
  "Reads `file` unless it is already loaded. The indexer rewrites the file
  when it finishes, so a new timestamp also means there is a new index."
  [^File file]
  (let [current [(.getCanonicalPath file) (.lastModified file)]]
    (if (= current @loaded-configuration)
      (.maybeRefreshIndexSearchers env)
      (do (reset! loaded-configuration nil)
          (.releaseIndexSearchers env)
          (.readConfiguration env file)
          (reset! loaded-configuration current)))))

(defn run
  "Prints every result to *out*, keeping the index open for later searches.
  Searches the project given by :conf, or else the closest one containing
  :dir, which defaults to the current directory.
  `env` is a singleton holding one configuration, so searches are serialized."
  [opts]
  (locking env
    (ensure-configuration (if (:conf opts)
                            (conf/explicit-conf (:conf opts))
                            (conf/find-conf (or (:dir opts) "."))))
    (let [engine (search-engine opts)]
      (try
        (show-results engine opts)
        (finally
          (.destroy engine))))))

(defn search [opts]
  (try
    (run opts)
    (finally
      (.shutdownSearchExecutor env))))
