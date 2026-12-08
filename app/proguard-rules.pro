# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Keep line numbers and source file info for crash stack traces
-keepattributes SourceFile,LineNumberTable

# Google Mobile Ads (AdMob) SDK
-keep public class com.google.android.gms.ads.** {
   public *;
}
-keep public class com.google.ads.** {
   public *;
}

# AndroidX DataStore Preferences & Protobuf lite
-keepclassmembers class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite {
   <fields>;
}

# Preserve Kotlin metadata annotations used by reflection/serialization helpers
-keep class kotlin.Metadata { *; }

# Suppress harmless R8 missing-class warnings for optional platform APIs
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.codehaus.mojo.animal_sniffer.IgnoreJRERequirement
