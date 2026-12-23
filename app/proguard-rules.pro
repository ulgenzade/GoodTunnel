# GoodTunnel ProGuard / R8 rules

# Keep native bridge and SocketProtector callback invoked from JNI
-keep class com.goodtunnel.app.nativebridge.NativeEngineBridge {
    *;
}
-keep interface com.goodtunnel.app.nativebridge.SocketProtector {
    public boolean protect(int);
}
-keepclassmembers class * implements com.goodtunnel.app.nativebridge.SocketProtector {
    public boolean protect(int);
}

# Keep Android system-instantiated components
-keep class com.goodtunnel.app.vpn.GoodTunnelTileService {
    *;
}
-keep class com.goodtunnel.app.**.GoodTunnelWidgetProvider {
    *;
}
-keep class com.goodtunnel.app.**.BootReceiver {
    *;
}

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.goodtunnel.app.profile.**$$serializer { *; }
-keepclassmembers class com.goodtunnel.app.profile.** {
    *** Companion;
}
-keepclasseswithmembers class com.goodtunnel.app.profile.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.goodtunnel.app.adblock.**$$serializer { *; }
-keepclassmembers class com.goodtunnel.app.adblock.** {
    *** Companion;
}
-keepclasseswithmembers class com.goodtunnel.app.adblock.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.goodtunnel.app.diagnostics.**$$serializer { *; }
-keepclassmembers class com.goodtunnel.app.diagnostics.** {
    *** Companion;
}
-keepclasseswithmembers class com.goodtunnel.app.diagnostics.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Strip verbose, debug, and info logs in release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
