(ns clj-opengrok.conf
  "Locating projects and their OpenGrok configuration file."
  (:require
   [clojure.java.io :as io]
   [clojure.string :as string])
  (:import
   (java.io File)))

(defn data-root
  "Directory where the index of the project in `dir` is stored."
  ^File [dir]
  (io/file dir ".opengrok"))

(defn conf-file
  "Configuration file of the project in `dir`."
  ^File [dir]
  (io/file (data-root dir) "configuration.xml"))

(defn absolute-file
  "Returns `path` as an absolute file without . and .. segments. Expands a
  leading ~, which no shell does for paths sent to the server."
  ^File [path]
  (let [path (if (or (= path "~") (string/starts-with? path "~/"))
               (str (System/getProperty "user.home") (subs path 1))
               path)]
    (.. (io/file path) toPath toAbsolutePath normalize toFile)))

(defn existing-directory
  ^File [path]
  (let [dir (absolute-file path)]
    (when-not (.isDirectory dir)
      (throw (ex-info (str "no such directory: " dir) {})))
    dir))

(defn- no-index [message]
  (ex-info (str message ", run `clj-opengrok index` in the project first") {}))

(defn explicit-conf
  "Configuration for `path`, a project directory or a configuration file."
  ^File [path]
  (let [file (absolute-file path)
        conf (if (.isDirectory file) (conf-file file) file)]
    (when-not (.isFile conf)
      (throw (no-index (str "no index at " conf))))
    conf))

(defn find-conf
  "Configuration of the closest project containing `dir`."
  ^File [dir]
  (let [start (existing-directory dir)]
    (or (->> (iterate #(.getParentFile ^File %) start)
             (take-while some?)
             (map conf-file)
             (filter #(.isFile ^File %))
             first)
        (throw (no-index (str "no index in " start
                              " or its parent directories"))))))
