plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// 单手机双实例真机验收：-PaerieTestInstance=b 构建第二个可共存包名，不影响正式包
val testInstance = providers.gradleProperty("aerieTestInstance").orNull

android {
    namespace = "app.aerie.qian"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = if (testInstance == "b") "app.aerie.qian.b" else "app.aerie.qian"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        manifestPlaceholders["appLabel"] = if (testInstance == "b") "栖安 B" else "栖安"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 阶段 0 占位；阶段 4 替换为正式签名配置
            signingConfig = signingConfigs.getByName("debug")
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
    testImplementation(libs.junit)
}
