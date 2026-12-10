# Keep IME Service entry point
-keep class com.mirabelle.keyboard.BilingualImeService { *; }

# Shrink only: names and lines stay readable in crash.jsonl.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
