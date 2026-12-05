Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "D:\git\word-sketch-lucene"
WshShell.Run "cmd /c java -jar target\concept-sketch-2.0.0-SNAPSHOT-shaded.jar server --index D:\corpora_philsci\fpsyg_index_bl5 --port 8080", 0, True
