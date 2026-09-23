(ns build
  (:refer-clojure :exclude [test])
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [clojure.tools.build.api :as b]))

(def lib 'clj-opengrok)
(def version
  "Version of OpenGrok, and of clj-opengrok. To update, change only this."
  "1.15.1")

(def class-dir "target/classes")
(def uber-file (format "target/%s-%s-standalone.jar" (name lib) version))

(def lib-dir "lib")

(defn- run [& args]
  (when-not (zero? (:exit (b/process {:command-args args})))
    (throw (ex-info (str "failed: " (str/join " " args)) {}))))

(defn opengrok
  "Downloads the jars of OpenGrok to lib unless they are already there."
  [_]
  (let [marker (io/file lib-dir "VERSION")
        dist (str "opengrok-" version)
        archive (str "target/" dist ".tar.gz")]
    (when-not (and (.exists marker) (= version (slurp marker)))
      (println "Downloading OpenGrok" version)
      (.mkdirs (io/file "target"))
      (run "curl" "-fsSL" "--retry" "2" "-o" archive
        (format "https://github.com/oracle/opengrok/releases/download/%s/%s.tar.gz"
                version dist))
      (run "tar" "-xzf" archive "-C" "target")
      (b/delete {:path lib-dir})
      (doseq [^java.io.File jar (.listFiles (io/file "target" dist "lib"))
              :when (str/ends-with? (.getName jar) ".jar")]
        (b/copy-file {:src (str jar) :target (str lib-dir "/" (.getName jar))}))
      (spit marker version))))

(defn- jars []
  (->> (.listFiles (io/file lib-dir))
       (map str)
       (filter #(str/ends-with? % ".jar"))
       sort))

(def basis
  "Dependencies of deps.edn and the jars of OpenGrok."
  (delay
    (opengrok nil)
    (let [basis (b/create-basis {:project "deps.edn"})]
      (-> basis
          (update :classpath-roots into (jars))
          (update :libs into (for [jar (jars)]
                               [(symbol "opengrok-lib" (.getName (io/file jar)))
                                {:paths [jar]}]))))))

(def jvm-opts
  ["-Xmx2g"
   "--enable-native-access=ALL-UNNAMED"
   "-Dclojure.tools.logging.factory=clojure.tools.logging.impl/jul-factory"])

(defn clean [_]
  (b/delete {:path "target"}))

(defn test
  "Indexes and searches a small project. Run it after changing the version."
  [_]
  (let [{:keys [exit]}
        (b/process
         (b/java-command
          {:basis (update @basis :classpath-roots conj "test")
           :java-opts jvm-opts
           :main 'clojure.main
           :main-args ["-m" "clj-opengrok.core-test"]}))]
    (when-not (zero? exit)
      (throw (ex-info "tests failed" {})))))

(defn uber [_]
  (clean nil)

  (b/copy-dir {:src-dirs ["src" "resources"]
               :target-dir class-dir})

  (b/compile-clj {:basis @basis
                  :ns-compile '[clj-opengrok.core]
                  :class-dir class-dir})

  (b/uber {:class-dir class-dir
           :uber-file uber-file
           :basis @basis
           :main 'clj-opengrok.core
           :main-class 'clj_opengrok.core
           :manifest {"Multi-Release" "true"
                      "Implementation-Version" version}}))

(defn- write-executable
  "Writes `header` followed by the uberjar to `path`. Java can run a jar
  with leading data, so the result is a self-contained launcher."
  [path header]
  (with-open [out (io/output-stream path)]
    (.write out (.getBytes ^String header "UTF-8"))
    (io/copy (io/file uber-file) out)))

(defn bin
  [_]
  (uber nil)

  (let [opts (str/join " " jvm-opts)]
    (write-executable "target/clj-opengrok"
                      (str "#!/usr/bin/env sh\n"
                           "exec java " opts " -jar \"$0\" \"$@\"\n"))

    (write-executable "target/clj-opengrok.bat"
                      (str "@echo off\r\n"
                           "java " opts " -jar \"%~f0\" %*\r\n"
                           "exit /b %errorlevel%\r\n")))

  (b/process {:command-args ["chmod" "+x" "target/clj-opengrok"]}))
