# R8 rules for the release build (app/build.gradle.kts).
#
# The app itself needs none: it reads no class or resource by name, and the screens and the push
# service are kept because AndroidManifest.xml names them. Firebase and ML Kit bring their own rules.
#
# Line numbers stay in crash reports; the file names do not.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
