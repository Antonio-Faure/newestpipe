# https://developer.android.com/build/shrink-code

## R8 full mode currently miscompiles Compose Material3 1.5 / Foundation 1.12 style SAM
## lambdas (empty synthetic Style class / devirtualization to Style$Companion), causing a
## release-only ClassCastException in StyleOuterNode.resolveStyleAndInvalidate when
## OutlinedTextField is composed. Keep shrinking but disable R8 optimizations.
-dontoptimize

## Helps debug release versions
-dontobfuscate

## Rules for NewPipeExtractor
-keep class org.schabi.newpipe.extractor.timeago.patterns.** { *; }
## Rules for Rhino and Rhino Engine
-keep class org.mozilla.javascript.* { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.javascript.engine.** { *; }
-keep class org.mozilla.classfile.ClassFileWriter
-dontwarn org.mozilla.javascript.JavaToJSONConverters
-dontwarn org.mozilla.javascript.tools.**
-keep class javax.script.** { *; }
-dontwarn javax.script.**
-keep class jdk.dynalink.** { *; }
-dontwarn jdk.dynalink.**

## Rules for ExoPlayer
-keep class com.google.android.exoplayer2.** { *; }

## Rules for OkHttp. Copy pasted from https://github.com/square/okhttp
-dontwarn okhttp3.**
-dontwarn okio.**

## See https://github.com/TeamNewPipe/NewPipe/pull/1441
-keepclassmembers class * implements java.io.Serializable {
    static final long serialVersionUID;
    !static !transient <fields>;
    private void writeObject(java.io.ObjectOutputStream);
    private void readObject(java.io.ObjectInputStream);
}

## For some reason NotificationModeConfigFragment wasn't kept (only referenced in a preference xml)
-keep class org.schabi.newpipe.settings.notifications.** { *; }

# Prevent R8 from stripping or renaming Protobuf internal fields
-keepclassmembers class * extends com.google.protobuf.GeneratedMessageLite {
    <fields>;
}

## Keep Kotlinx Serialization classes
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class org.schabi.newpipe.**$$serializer { *; }
-keepclassmembers class org.schabi.newpipe.** {
    *** Companion;
}
-keepclasseswithmembers class org.schabi.newpipe.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# See https://github.com/TeamNewPipe/NewPipe/issues/13508
-keep class org.ocpsoft.prettytime.i18n.Resources* { *; }

## Rules for youtubedl-android (yt-dlp integration)
-keep class com.yausername.youtubedl_android.** { *; }
-keep class com.yausername.youtubedl_common.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-dontwarn com.fasterxml.jackson.**

## Compose Foundation style API (used by Material3 1.5 OutlinedTextField and others).
## Without these keeps, R8 full mode merges the Style SAM lambdas and devirtualizes
## Style.applyStyle to Style.Companion, causing a release-only ClassCastException:
## "OutlinedTextFieldDefaults$$ExternalSyntheticLambda0 cannot be cast to Style$Companion".
-keep class androidx.compose.foundation.style.** { *; }
-keep interface androidx.compose.foundation.style.** { *; }
-keep class * implements androidx.compose.foundation.style.Style { *; }
-keep class * implements androidx.compose.foundation.style.CustomStyle { *; }
-keep class androidx.compose.material3.OutlinedTextFieldDefaults** { *; }
-keep class androidx.compose.material3.OutlinedTextField** { *; }
