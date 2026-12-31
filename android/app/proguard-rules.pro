# Copyright 2027 xiaoyu-hue
# SPDX-License-Identifier: Apache-2.0

# 栖安 Release 混淆规则：目标是提高逆向成本并剪除调试代码，
# 同时保证反射框架（Retrofit、OkHttp、Tink）在混淆后仍正常工作。

# 反射框架需要保留的元数据
-keepattributes Signature, InnerClasses, EnclosingMethod, *Annotation*, AnnotationDefault

# Retrofit：动态代理接口与泛型签名
-keep interface app.aerie.qian.core.network.AerieApi { *; }
-keepclassmembers,allowshrinking,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
-keep,allowobfuscation,allowshrinking interface retrofit2.Call
-keep,allowobfuscation,allowshrinking class retrofit2.Response
-keep,allowobfuscation,allowshrinking class kotlin.coroutines.Continuation
-keep class retrofit2.** { *; }
-dontwarn retrofit2.**

# OkHttp / Okio：可选平台依赖（Conscrypt、BouncyCastle、OpenJSSE）在缺失时告警即可
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**

# Tink：加密核心保守全保留，避免任何反射路径被误剪
-keep class com.google.crypto.tink.** { *; }
-dontwarn com.google.crypto.tink.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn com.google.api.client.**

# 完整性自检的指纹常量以字符串字面量参与比较，不参与反射，无需额外保留
