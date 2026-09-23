(ns clj-opengrok.core-test
  "Indexes and searches a real project, to notice changes in OpenGrok."
  (:require
   [clj-opengrok.index :as index]
   [clj-opengrok.search :as search]
   [clojure.java.io :as io]
   [clojure.java.shell :refer [sh]]
   [clojure.string :as string]
   [clojure.test :refer [deftest is run-tests testing use-fixtures]])
  (:import
   (java.nio.file Files)
   (java.nio.file.attribute FileAttribute)))

(def ^:dynamic ^:private *project* nil)

(defn- write [project path content]
  (let [file (io/file project path)]
    (io/make-parents file)
    (spit file content)))

(defn- git [project & args]
  (let [{:keys [exit err]}
        (apply sh "git" "-c" "user.name=test" "-c" "user.email=test@example.com"
               (concat args [:dir project]))]
    (when-not (zero? exit)
      (throw (ex-info err {})))))

(defn- delete-tree [file]
  (run! io/delete-file (reverse (file-seq file))))

(use-fixtures :once
  (fn [run]
    (let [project (.getCanonicalFile
                   (.toFile (Files/createTempDirectory
                             "clj-opengrok" (make-array FileAttribute 0))))]
      (try
        (write project "src/b.c" "int main(void) {\n  return hello;\n}\n")
        (write project "src/a.java" "class Main { String s = \"hello\"; }\n")
        (write project "target/ignored.c" "int hello;\n")
        (dotimes [i 60]
          (write project (format "many/m%02d.c" i) "many many\nmany\n"))
        (git project "init" "-q")
        (git project "add" ".")
        (git project "commit" "-q" "-m" "zebra commit")
        (.setLastModified (io/file project "src/b.c") 1000000000000)
        (with-out-str (index/index {:src-root (str project)}))
        (binding [*project* project]
          (run))
        (finally
          (delete-tree project))))))

(defn- output [opts]
  (with-out-str (search/run (merge {:dir (str *project* "/src")} opts))))

(defn- results
  "Result lines, relative to the project."
  [opts]
  (->> (string/split-lines (output opts))
       (filter #(string/starts-with? % (str *project*)))
       (map #(subs % (inc (count (str *project*)))))))

(deftest search-test
  (testing "definition, reference and text"
    (is (= ["src/b.c:1: int <b>main</b>(void) {"] (results {:def "main"})))
    (is (= ["src/b.c:2:   return <b>hello</b>;"] (results {:ref "hello"})))
    (is (= 2 (count (results {:text "hello"})))))
  (testing "path"
    (is (= ["src/b.c:1: ..."] (results {:path "b.c"}))))
  (testing "history"
    (let [[line :as lines] (results {:hist "zebra" :path "b.c"})]
      (is (= 1 (count lines)))
      (is (re-find #"^src/b\.c:: [0-9a-f]+ .*<b>zebra</b> commit" line))))
  (testing "type"
    (is (= ["src/b.c:2:   return <b>hello</b>;"]
           (results {:text "hello" :type "c"}))))
  (testing "sort"
    (let [files #(map (fn [line] (first (string/split line #":"))) (results %))]
      (is (= ["src/a.java" "src/b.c"] (files {:text "hello" :sort "path"})))
      (is (= ["src/a.java" "src/b.c"] (files {:text "hello" :sort "date"}))))))

(deftest pages-test
  (let [lines (string/split-lines (output {:text "many"}))]
    (is (= ["clj-opengrok> 1/3" "clj-opengrok> 2/3" "clj-opengrok> 3/3"]
           (filter #(string/starts-with? % "clj-opengrok>") lines))))
  (is (= 120 (count (distinct (results {:text "many"})))))
  (is (not (string/includes? (output {:text "many" :quiet true})
                             "clj-opengrok>"))))

(deftest no-results-test
  (is (string/includes? (output {:text "nosuchword"}) "No match found."))
  (is (thrown-with-msg? Exception #"nothing to search for" (output {})))
  (is (thrown-with-msg? Exception #"invalid query" (output {:text "(broken"}))))

(defn -main []
  (let [{:keys [fail error]} (run-tests 'clj-opengrok.core-test)]
    (System/exit (if (zero? (+ fail error)) 0 1))))
