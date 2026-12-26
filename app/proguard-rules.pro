# Keep line numbers for readable stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ZXing looks readers up by enum, nothing reflective, but keep the result types stable.
-dontwarn com.google.zxing.**

# Google's text recognition looks its parts up by name and makes them with their empty
# constructor. Its own rules keep the classes and not the constructors, which R8 takes at its
# word: photographing a quote then finds no text, and nothing else says that something is wrong.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
