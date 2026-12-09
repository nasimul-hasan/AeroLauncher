# Keep all AeroLauncher classes and members intact for reflection & unit tests,
# while letting R8 strip ~14MB of unused Jetpack Compose / Material3 / stdlib classes.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
-keep class com.example.** { *; }
