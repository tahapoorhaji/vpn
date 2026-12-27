# =====================================================================
# R8 Full Mode Production Keep Rules — VEGA VPN (Kotlin 2.3 + Hilt + Tink + SQLCipher + Room)
# =====================================================================
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,AnnotationDefault,Exceptions,*Annotation*

# Kotlin Serialization (compile-time generated serializers & companions)
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
    static ** Companion;
}
-keep,includedescriptorclasses class com.vegavpn.core.model.**$$serializer { *; }
-keepclassmembers class com.vegavpn.core.model.** {
    *** Companion;
}
-keep class com.vegavpn.core.model.** { *; }

# Google Tink & Shaded Protobuf (CRITICAL: prevents Release startup crash on Keystore/AEAD)
-keep class com.google.crypto.tink.** { *; }
-keep class com.google.crypto.tink.shaded.protobuf.** { *; }
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite { *; }
-keep class com.google.crypto.tink.integration.android.** { *; }

# SQLCipher & Room Database (CRITICAL: prevents Release DB open / migration / DAO crash)
-keep class net.zetetic.** { *; }
-keep class net.sqlcipher.** { *; }
-keep class androidx.room.** { *; }
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class **_Impl { *; }
-keep class com.vegavpn.core.database.** { *; }

# Hilt / Dagger / ViewModels / SavedState
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class * extends androidx.lifecycle.AndroidViewModel {
    <init>(...);
}

# DataStore, OkHttp, SnakeYAML, AboutLibraries, Vico, Compose Unstyled, Shimmer, Sonner, Reorderable, Squircle
-keep class androidx.datastore.** { *; }
-keep class it.krzeminski.snakeyaml.engine.** { *; }
-keep class com.mikepenz.aboutlibraries.** { *; }
-keep class com.patrykandpatrick.vico.** { *; }
-keep class com.composeunstyled.** { *; }
-keep class com.composables.core.** { *; }
-keep class com.dokar.sonner.** { *; }
-keep class com.valentinilk.shimmer.** { *; }
-keep class sh.calvin.reorderable.** { *; }
-keep class androidx.core.splashscreen.** { *; }

# Native JNI Bridges & VPN Service (libbox, libawg-go, libvega_openvpn3, libhev-socks5-tunnel)
-keep class com.vegavpn.engine.** { *; }
-keep class com.vegavpn.core.vpn.VegaVpnService { *; }
-keep class com.vegavpn.core.vpn.VegaBootReceiver { *; }
-keep class hev.htproxy.** { *; }
-keep class io.nekohasekai.libbox.** { *; }
-keep class * implements io.nekohasekai.libbox.PlatformInterface { *; }
-keep class * implements io.nekohasekai.libbox.CommandServerHandler { *; }
-keep class * implements io.nekohasekai.libbox.InterfaceUpdateListener { *; }
-keep class * implements io.nekohasekai.libbox.NetworkInterfaceIterator { *; }
-keep class * implements io.nekohasekai.libbox.StringIterator { *; }
-keep class go.** { *; }

# Keep Crash Recorder & Diagnostics intact
-keep class com.vegavpn.core.diagnostics.** { *; }

# Suppress optional platform/transitive warnings
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
-dontwarn android.crypto.hpke.**
-dontwarn com.google.crypto.tink.hybrid.internal.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.**
-dontwarn org.slf4j.**
-dontwarn com.sun.jna.**
-dontwarn io.nekohasekai.libbox.**
-dontwarn hev.htproxy.**
-dontwarn it.krzeminski.snakeyaml.**
-dontwarn okhttp3.**
-dontwarn kotlin.Metadata
