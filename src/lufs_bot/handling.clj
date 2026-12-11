(ns lufs-bot.handling
  (:require
    [tg-bot-api.telegram :as telegram]
    [clojure.java.io :as io]
    [lufs-clj.core :as lufs]
    [me.raynes.conch :as conch]
    [me.raynes.conch.low-level :as low-level]
    [clojure.string :as str]))


(defmacro with-safe-log
  "
  A macro to wrap Telegram calls (prevent the whole program from crushing).
  "
  [& body]
  `(try
     ~@body
     (catch Throwable e#
       (println (ex-message e#)))))


(defn regex-file-seq
  "Lazily filter a directory based on a regex."
  [re dir]
  (filter #(re-find re (.getPath %)) (file-seq dir)))


(defn slurp-delete
  [path]
  
  (let [res (slurp path)]
    
    (clojure.java.io/delete-file path)
    res))

(defn true-peak
  "measures true peak using ffmpeg
   will fix later"
  [filename]
  
  (conch/let-programs [ffmpeg "/opt/homebrew/bin/ffmpeg"]
    
    (ffmpeg 
      "-nostats"
      "-i" filename
      "-filter_complex" "ebur128=peak=true"
      "-f" "null"
      "-loglevel" "panic"
      "-report"
      "-"))
  (->> (regex-file-seq #"ffmpeg" (clojure.java.io/file "."))
    first
    slurp-delete
    (re-find #"Peak:\s*[-+]?[0-9]*(\.[0-9]+)*\ dBFS")
    first
    (re-find #"[+-]?([0-9]*[.])?[0-9]+")
    first
    parse-double))


(def LOADING "⏳")


(defn copy [uri file]
  (with-open [in (clojure.java.io/input-stream uri)
              out (clojure.java.io/output-stream file)]
    (clojure.java.io/copy in out)
    file))

(defn ypoc [file uri]
  (copy uri file))


(defn entry->str
  [e]
  (let [k (first e)
        v (second e)]
    (if (not= k LOADING)
      (str (name k) 
        (reduce str (repeat (- 12 
                              (count (name k)))
                              " "))
        (reduce str (repeat (- 6
                              (count (format "%.1f" (double v))))
                              " "))
        
        (format "%.1f" (double v)) "\n")
      (str  k "\n"))))


(defn parse-lufses
  [lufses-map]
  (reduce str (concat "```\n" (map entry->str (vec lufses-map)) "```")))


(defn the-handler 
  "Bot logic here"
  [config {:keys [message]}]
  
  
  (cond
    
    (and 
      (some? (:audio message))
      #_(> 20000000 (get-in message [:audio :file_size])))
    (let [filename
          (->
            (with-safe-log
              (telegram/get-file 
              config
              (get-in message [:audio :file_id])))
            :file_path
            (str/split #"/")
            last)
          
          file
          (->> filename
            (format "%s/%s" (:file-server config))
            (ypoc (format "/tmp/%s" filename)))]
      
      (conch/let-programs [make "/usr/bin/make"]          
        
          (make "mu" (format "filename=/tmp/%s" filename)
            ))
      
      (telegram/send-photo config
        (get-in message [:chat :id])
        (slurp "/tmp/vl.png")))
    
    
    
    (nil? (:audio message))
    (with-safe-log
      (telegram/send-message
            config
            (get-in message [:chat :id])
            "Пришлите аудио, и я посчитаю его громкость"))))









(comment
  
  
  (defn vl-pipeline []
  ;; 1. Start the first process: mu 'Shortcut Input (File Path)'
  ;; Note: The single quotes are part of the argument string here
  (let [mu-proc (low-level/proc "mu" "/tmp/file_0.mp3")
        
        ;; 2. Start the second process: vl-convert vl2png ...
        vl-proc (low-level/proc "vl-convert" "vl2png" 
                         "--vl-version" "6.1" 
                         "--input" "/tmp/vl.json" 
                         "--output" "/tmp/vl.png" 
                         "--ppi" "300")]

    ;; 3. Redirect stdout from mu to the stdin of vl-convert
    ;; We use a future to avoid blocking the main thread while copying
    (future 
      (with-open [out (io/reader (:out mu-proc))]
        (with-open [in (io/writer (:in vl-proc))]
          (io/copy out in))))
    
    ;; 4. Read the output/errors to ensure the process completes
    (let [output (low-level/stream-to-string vl-proc :out)
          error  (low-level/stream-to-string vl-proc :err)]
      (println "Output:" output)
      (when (seq error) (println "Error:" error))
      
      ;; Check exit code (optional)
      (println "Exit Code:" (low-level/exit-code vl-proc)))))

(vl-pipeline)
  
  
  
  )










