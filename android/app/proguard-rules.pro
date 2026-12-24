# Keep UniFFI / JNA generated symbols, structs, and async callbacks
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keepclassmembers class * extends com.sun.jna.Structure {
    public <fields>;
    public <methods>;
}
-keepclassmembers class * implements com.sun.jna.Callback { *; }
-keep class uniffi.** { *; }
-keepclassmembers class uniffi.** { *; }

# JNA desktop AWT/Beans references not present on Android
-dontwarn java.awt.**
-dontwarn java.beans.**

# Media3 & Coil 3 ship consumer rules in their AARs; keep our PlaybackService entry point explicitly
-keep class com.twitchnitro.app.player.PlaybackService { *; }
