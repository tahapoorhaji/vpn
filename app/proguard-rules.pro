# R8 Full Mode keep rules for VEGA VPN JNI, Serialization, Room, SQLCipher & Tink
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
-keep class kotlinx.serialization.** { *; }
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-keep class com.vegavpn.core.model.** { *; }
-keep class com.vegavpn.engine.** { *; }
-keep class hev.htproxy.TProxyService { *; }
-keep class it.krzeminski.snakeyaml.engine.** { *; }
-keep class net.zetetic.** { *; }
-keep class com.google.crypto.tink.** { *; }
-keep class io.nekohasekai.libbox.** { *; }
-keep class go.** { *; }
-keep class androidx.room.** { *; }
-keep class com.vegavpn.core.database.** { *; }
-keep class com.mikepenz.aboutlibraries.** { *; }
-dontwarn java.lang.management.**
-dontwarn javax.naming.**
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
