Set WshShell = CreateObject("WScript.Shell")
WshShell.CurrentDirectory = "D:\git\word-sketch-lucene\webapp"
WshShell.Run "cmd /c python -m http.server 3000", 0, True
