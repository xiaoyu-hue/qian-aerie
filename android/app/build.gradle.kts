// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// 单手机双实例真机验收：-PaerieTestInstance=b 构建第二个可共存包名，不影响正式包
val testInstance = providers.gradleProperty("aerieTestInstance").orNull

// 正式签名：keystore 与口令不进入仓库，仅从本机 ~/.gradle/gradle.properties（或环境变量）读取。
// 约定 keystore 文件名与别名均为 qian.app，应用 ID 仍为 app.aerie.qian。
fun signingValue(gradleProperty: String, envName: String): String? =
    providers.gradleProperty(gradleProperty).orNull?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(envName).orNull?.takeIf { it.isNotBlank() }

val releaseKeystorePath = signingValue("aerieSigningStoreFile", "AERIE_KEYSTORE_PATH")
val releaseStorePassword = signingValue("aerieSigningStorePassword", "AERIE_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("aerieSigningKeyAlias", "AERIE_KEY_ALIAS") ?: "qian.app"
val releaseKeyPassword = signingValue("aerieSigningKeyPassword", "AERIE_KEY_PASSWORD") ?: releaseStorePassword
val releaseSigningReady = releaseKeystorePath != null && File(releaseKeystorePath).isFile && releaseStorePassword != null

android {
    namespace = "app.aerie.qian"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = if (testInstance == "b") "app.aerie.qian.b" else "app.aerie.qian"
        minSdk = 26
        targetSdk = 36
        versionCode = 8
        versionName = "1.4.1"
        manifestPlaceholders["appLabel"] = if (testInstance == "b") "栖安 B" else "栖安"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseKeystorePath != null && File(releaseKeystorePath).isFile && releaseStorePassword != null) {
            create("release") {
                storeFile = File(releaseKeystorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // 混淆 + 资源收缩：提高逆向成本、剪除调试死分支；keep 规则见 proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val releaseSigning = signingConfigs.findByName("release")
            when {
                releaseSigning != null -> signingConfig = releaseSigning
                releaseKeystorePath != null ->
                    throw GradleException("正式签名配置不完整：找不到 keystore 文件或缺少口令（AERIE_KEYSTORE_PATH=$releaseKeystorePath）")
                else -> logger.lifecycle("未设置 AERIE_KEYSTORE_PATH：release 构建将产出未签名包，不用于发布")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests {
            // Robolectric 加载 Android 资源与 Manifest（Compose 界面测试在 JVM 运行，无需模拟器）
            isIncludeAndroidResources = true
        }
    }
}

// 正式签名包的输出文件名固定为 qian.app.apk（应用 ID 仍为 app.aerie.qian）；未签名包保持默认名
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        if (releaseSigningReady) {
            variant.outputs.forEach { output -> output.outputFileName.set("qian.app.apk") }
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.tink.android)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.scalars)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.coil.compose)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.biometric)
    testImplementation(libs.json.jvm)
    testImplementation(libs.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
