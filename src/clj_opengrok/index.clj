(ns clj-opengrok.index
  (:require
   [clj-opengrok.conf :as conf]
   [clojure.java.shell :as shell]
   [clojure.string :refer [split trim-newline]])
  (:import
   (org.opengrok.indexer.index Indexer)))

(def ^{:private true}
  into-vector
  (comp vec flatten vector))

(defn- ctags [cmd]
  (trim-newline (:out (shell/sh cmd "ctags"))))

(defn- get-ctag-path-in-system []
  (let [^String os (get (System/getProperties) "os.name")]
    (if (.contains os "Windows")
      (ctags "where")
      (ctags "which"))))

(def ^:private default-ignore-directories
  "Build output, dependencies and caches. Names that often hold sources too,
  such as build, bin, lib and vendor, are left out on purpose."
  ["out" "target" "dist" "node_modules" "__pycache__" "venv" ".venv" ".tox"
   ".mypy_cache" ".pytest_cache" ".gradle" ".idea" ".vscode" ".cache" ".next"
   ".cpcache" ".clj-kondo" ".lsp"])

(def ^:private default-ignore-files
  ["*.o" "*.obj" "*.a" "*.lib" "*.so" "*.dylib" "*.dll" "*.exe"
   "*.class" "*.jar" "*.war" "*.pyc" "*.elc"
   "*.zip" "*.tar" "*.gz" "*.tgz" "*.bz2" "*.xz" "*.7z" "*.rar"
   "*.min.js" "*.min.css" ".DS_Store"])

(defn- ignore-args
  "Patterns given by the user replace the default ones and apply to both files
  and directories, which OpenGrok tells apart by the prefixes f: and d:. The
  index itself is always ignored."
  [opts]
  (let [patterns (if (:ignore opts)
                   (mapcat (juxt #(str "f:" %) #(str "d:" %))
                           (remove empty? (split (:ignore opts) #":")))
                   (concat (map #(str "d:" %) default-ignore-directories)
                           (map #(str "f:" %) default-ignore-files)))]
    (interleave (repeat "-i") (cons "d:.opengrok" patterns))))

(defn- get-args [opts]
  (let [ctags     (get-ctag-path-in-system)
        src-root  (conf/existing-directory (or (:src-root opts) "."))
        data-root (str (conf/data-root src-root))
        conf      (str (conf/conf-file src-root))]
    (into-vector
     "-S" "."
     "-W" conf
     "-c" ctags
     "-d" data-root
     "-s" (str src-root)
     "-G"
     "-H"
     "-e"
     "-q"
     (ignore-args opts))))

(defn index [opts]
  (Indexer/runMain
   (into-array
    (filter identity (get-args opts))))
  (println "\nIndexing complete."))
