# PocketCraft Play Store R8 / ProGuard Rules

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keepclasseswithmembers class kotlinx.serialization.json.** { kotlinx.serialization.KSerializer serializer(...); }
-keep,includedescriptorclasses class com.pratwhou.pocketcraft.**$$serializer { *; }
-keepclassmembers class com.pratwhou.pocketcraft.** { *** Companion; }
-keepclasseswithmembers class com.pratwhou.pocketcraft.** { kotlinx.serialization.KSerializer serializer(...); }

# Android JNDI shims for MCProtocolLib NettyHelper
-keep class com.sun.jndi.dns.** { *; }
-keep class javax.naming.directory.** { *; }

# MCProtocolLib & Netty (reflection-based packet serialization)
-keep class org.geysermc.mcprotocollib.** { *; }
-keep class org.cloudburstmc.** { *; }
-keep class io.netty.** { *; }
-keep class io.airlift.** { *; }
-dontwarn io.netty.**
-dontwarn io.airlift.**
-dontwarn org.geysermc.mcprotocollib.**
-dontwarn org.cloudburstmc.**
-dontwarn net.kyori.**
-dontwarn org.slf4j.**
-dontwarn java.lang.invoke.**
-dontwarn sun.misc.**

# OkHttp & Bedrock Auth / JOSE
-keep class net.raphimc.** { *; }
-keep class net.lenni0451.** { *; }
-keep class org.jose4j.** { *; }
-dontwarn net.raphimc.**
-dontwarn net.lenni0451.**
-dontwarn org.jose4j.**
-dontwarn java.awt.**
-dontwarn javax.naming.**
-dontwarn okhttp3.**
-dontwarn okio.**

# Google Mobile Ads (AdMob) & WorkManager
-keep class com.google.android.gms.ads.** { *; }
-keep class androidx.work.** { *; }
-dontwarn com.google.android.gms.**
-dontwarn androidx.work.**
